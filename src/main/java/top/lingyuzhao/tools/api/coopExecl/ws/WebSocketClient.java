package top.lingyuzhao.tools.api.coopExecl.ws;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * WebSocket 底层封装：连接生命周期、自动重连、发送队列、心跳。
 *
 * <p><b>自动重连策略</b>：
 * <ul>
 *   <li>指数退避：1s, 2s, 4s, 8s, 16s, 30s, 30s...</li>
 *   <li>20% 随机抖动，避免多客户端同时重连。</li>
 *   <li>连接成功后重置计数。</li>
 * </ul>
 *
 * <p><b>线程模型</b>：
 * <ul>
 *   <li>Callback 由 HttpClient 内部线程池触发，回调中不应执行阻塞逻辑。</li>
 *   <li>发送由单一 {@code collabtable-ws-sender} 线程串行执行。</li>
 *   <li>心跳与重连由 {@code collabtable-ws-scheduler} 调度。</li>
 * </ul>
 */
public class WebSocketClient {

    private static final Logger log = LoggerFactory.getLogger(WebSocketClient.class);

    private static final long BASE_RECONNECT_DELAY_MS = 1000L;
    private static final long MAX_RECONNECT_DELAY_MS = 30_000L;
    private static final long HEARTBEAT_INTERVAL_SECONDS = 30;

    /** 回调接口 —— 由 CollabTableClient 实现 */
    public interface Handler {
        void onConnected();
        void onDisconnected(String reason, int code);
        void onMessage(String rawJson);
        void onError(Throwable error);
        void onReconnectScheduled(int attempt, long delayMs);
    }

    private final URI wsUri;
    private final HttpClient httpClient;
    private final Handler handler;

    // 调度器
    private final ScheduledExecutorService scheduler =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "collabtable-ws-scheduler");
                t.setDaemon(true);
                return t;
            });

    // 发送队列（单线程消费）
    private final BlockingQueue<String> sendQueue = new LinkedBlockingQueue<>();
    private final Thread senderThread;
    private final ExecutorService sendExecutor =
            Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "collabtable-ws-sender");
                t.setDaemon(true);
                return t;
            });

    // 分片接收缓冲（WebSocket 可能把一条文本消息拆成多帧）
    private final StringBuilder textBuffer = new StringBuilder();

    // 状态
    private volatile WebSocket webSocket;
    private volatile boolean connected = false;
    private volatile boolean closed = false;
    private volatile boolean shouldReconnect = true;
    private final AtomicInteger reconnectAttempts = new AtomicInteger(0);
    private volatile ScheduledFuture<?> heartbeatFuture;

    public WebSocketClient(String wsUrl, HttpClient httpClient, Handler handler) {
        this.wsUri = URI.create(wsUrl);
        this.httpClient = httpClient;
        this.handler = handler;
        this.senderThread = new Thread(this::senderLoop, "collabtable-ws-sender");
        this.senderThread.setDaemon(true);
        this.senderThread.start();
    }

    // ---------- 公共 API ----------

    /** 建立连接（异步）。若已连接则忽略。 */
    public synchronized void connect() {
        if (closed || connected) return;
        doConnect();
    }

    /** 优雅关闭：停止心跳、清空队列、不再重连。 */
    public synchronized void close() {
        closed = true;
        shouldReconnect = false;
        stopHeartbeat();
        sendQueue.clear();
        WebSocket ws = this.webSocket;
        this.webSocket = null;
        this.connected = false;
        if (ws != null) {
            try {
                ws.sendClose(WebSocket.NORMAL_CLOSURE, "client closing")
                        .get(5, TimeUnit.SECONDS);
            } catch (Exception e) {
                log.debug("Error while closing WebSocket", e);
            }
        }
        scheduler.shutdownNow();
        sendExecutor.shutdownNow();
        senderThread.interrupt();
    }

    /** 发送文本消息。未连接时返回 false。 */
    public boolean send(String json) {
        if (!connected) {
            log.warn("WebSocket not connected, message dropped: {}", abbreviate(json));
            return false;
        }
        sendQueue.offer(json);
        return true;
    }

    public boolean isConnected() { return connected; }

    // ---------- 连接生命周期 ----------

    private void doConnect() {
        log.info("Connecting WebSocket: {}", wsUri);
        httpClient.newWebSocketBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .buildAsync(wsUri, new ListenerImpl())
                .whenComplete((ws, error) -> {
                    if (error != null) {
                        log.warn("WebSocket connect failed", error);
                        handler.onError(unwrap(error));
                        scheduleReconnect();
                    } else {
                        this.webSocket = ws;
                        this.connected = true;
                        this.reconnectAttempts.set(0);
                        log.info("WebSocket connected: {}", wsUri);
                        startHeartbeat();
                        handler.onConnected();
                    }
                });
    }

    private void handleDisconnected(String reason, int code) {
        if (!connected) return;
        connected = false;
        stopHeartbeat();
        sendQueue.clear(); // 丢弃陈旧消息
        log.info("WebSocket disconnected: code={}, reason={}", code, reason);
        handler.onDisconnected(reason, code);
        scheduleReconnect();
    }

    private void scheduleReconnect() {
        if (closed || !shouldReconnect) return;
        int attempt = reconnectAttempts.incrementAndGet();
        long delay = computeBackoffDelay(attempt);
        log.info("Scheduling reconnect attempt {} in {}ms", attempt, delay);
        handler.onReconnectScheduled(attempt, delay);
        scheduler.schedule(() -> {
            if (!closed && shouldReconnect) doConnect();
        }, delay, TimeUnit.MILLISECONDS);
    }

    /** 指数退避 + 20% 抖动 */
    private long computeBackoffDelay(int attempt) {
        long exp = BASE_RECONNECT_DELAY_MS * (1L << Math.min(attempt - 1, 10));
        long capped = Math.min(exp, MAX_RECONNECT_DELAY_MS);
        long jitter = (long) (capped * 0.2 * Math.random());
        return capped + jitter;
    }

    // ---------- 心跳 ----------

    private void startHeartbeat() {
        stopHeartbeat();
        heartbeatFuture = scheduler.scheduleAtFixedRate(() -> {
            if (connected) {
                send("{\"type\":\"ping\"}");
            }
        }, HEARTBEAT_INTERVAL_SECONDS, HEARTBEAT_INTERVAL_SECONDS, TimeUnit.SECONDS);
    }

    private void stopHeartbeat() {
        ScheduledFuture<?> f = heartbeatFuture;
        if (f != null) {
            f.cancel(false);
            heartbeatFuture = null;
        }
    }

    // ---------- 发送线程 ----------

    private void senderLoop() {
        while (!Thread.currentThread().isInterrupted()) {
            try {
                String msg = sendQueue.poll(1, TimeUnit.SECONDS);
                if (msg == null) continue;
                WebSocket ws = this.webSocket;
                if (ws == null) continue;
                try {
                    ws.sendText(msg, true).get(10, TimeUnit.SECONDS);
                } catch (Exception e) {
                    log.warn("Failed to send WebSocket message: {}", e.getMessage());
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }

    // ---------- WebSocket Listener ----------

    private class ListenerImpl implements WebSocket.Listener {

        @Override
        public void onOpen(WebSocket webSocket) {
            webSocket.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            String completeMessage = null;
            synchronized (textBuffer) {
                textBuffer.append(data);
                if (last) {
                    completeMessage = textBuffer.toString();
                    textBuffer.setLength(0);
                }
            }
            webSocket.request(1);
            if (completeMessage != null) {
                try {
                    handler.onMessage(completeMessage);
                } catch (Exception e) {
                    log.error("Message handler error", e);
                    handler.onError(e);
                }
            }
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            handleDisconnected(reason, statusCode);
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            log.warn("WebSocket error", error);
            handler.onError(error);
            // 注意: 之后 onClose 会被调用，在那里处理重连
        }
    }

    private static Throwable unwrap(Throwable t) {
        if (t instanceof CompletionException && t.getCause() != null) return t.getCause();
        return t;
    }

    private static String abbreviate(String s) {
        if (s == null) return "null";
        return s.length() <= 80 ? s : s.substring(0, 80) + "...";
    }
}