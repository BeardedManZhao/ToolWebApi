package top.lingyuzhao.tools.api.coopExecl.http;

import top.lingyuzhao.tools.api.coopExecl.CollabTableException;
import top.lingyuzhao.tools.api.coopExecl.model.TableData;
import top.lingyuzhao.tools.api.coopExecl.utils.JsonUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * HTTP REST 接口封装。所有方法同步调用，内部复用同一个 HttpClient。
 */
public class HttpApiClient {

    private static final Logger log = LoggerFactory.getLogger(HttpApiClient.class);

    private final String baseUrl;
    private final HttpClient httpClient;

    public HttpApiClient(String baseUrl) {
        this.baseUrl = baseUrl.endsWith("/")
                ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    // ---------- 公共 API ----------

    /** GET /table/{id}/json —— 获取完整表格数据 */
    public TableData getTableJson(String tableId) {
        String url = baseUrl + "/table/" + encode(tableId) + "/json";
        String body = get(url);
        try {
            return JsonUtil.MAPPER.readValue(body, TableData.class);
        } catch (IOException e) {
            throw new CollabTableException("Failed to parse TableData from " + url, e);
        }
    }

    /** GET /table/{encryptedId}/show.json —— 加密 ID 版 */
    public TableData getShowJson(String encryptedId) {
        String url = baseUrl + "/table/" + encode(encryptedId) + "/show.json";
        String body = get(url);
        try {
            return JsonUtil.MAPPER.readValue(body, TableData.class);
        } catch (IOException e) {
            throw new CollabTableException("Failed to parse TableData from " + url, e);
        }
    }

    /** POST /table/{id}/replace —— 全量替换表格数据 */
    public void replaceTable(String tableId, TableData data) {
        String url = baseUrl + "/table/" + encode(tableId) + "/replace";
        String body = postJson(url, data);
        Map<String, Object> result = JsonUtil.toMap(body);
        if (!Boolean.TRUE.equals(result.get("ok"))) {
            throw new CollabTableException("Replace failed: " + result.get("msg"));
        }
    }

    /** POST /api/table/showcase/{id} —— 生成只读展示页 */
    public ShowcaseResult createShowcase(String tableId) {
        String url = baseUrl + "/api/table/showcase/" + encode(tableId);
        String body = postEmpty(url);
        Map<String, Object> result = JsonUtil.toMap(body);
        boolean ok = Boolean.TRUE.equals(result.get("ok"));
        String showcaseUrl = (String) result.get("url");
        String msg = (String) result.get("msg");
        return new ShowcaseResult(ok, showcaseUrl, msg);
    }

    /** GET /table/{encryptedId}/show.html —— 获取 HTML 展示页内容 */
    public String getShowHtml(String encryptedId) {
        String url = baseUrl + "/table/" + encode(encryptedId) + "/show.html";
        return get(url);
    }

    // ---------- 内部实现 ----------

    private String get(String url) {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .GET()
                .timeout(Duration.ofSeconds(15))
                .build();
        return execute(req, url);
    }

    private String postJson(String url, Object payload) {
        String json = JsonUtil.toJson(payload);
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .timeout(Duration.ofSeconds(30))
                .build();
        return execute(req, url);
    }

    private String postEmpty(String url) {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .POST(HttpRequest.BodyPublishers.noBody())
                .timeout(Duration.ofSeconds(15))
                .build();
        return execute(req, url);
    }

    private String execute(HttpRequest req, String url) {
        try {
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            int code = resp.statusCode();
            if (code >= 200 && code < 300) {
                return resp.body();
            }
            throw new CollabTableException("HTTP " + code + " from " + url + ": " + resp.body());
        } catch (IOException e) {
            throw new CollabTableException("HTTP request failed: " + url, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CollabTableException("HTTP request interrupted: " + url, e);
        }
    }

    private static String encode(String s) {
        if (s == null) return "";
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    /** 只读展示页结果 */
    public static final class ShowcaseResult {
        public final boolean ok;
        public final String url;
        public final String msg;
        public ShowcaseResult(boolean ok, String url, String msg) {
            this.ok = ok;
            this.url = url;
            this.msg = msg;
        }
    }
}