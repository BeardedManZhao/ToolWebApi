package top.lingyuzhao.tools.api.coopExecl;

/**
 * 库内统一异常。
 */
public class CollabTableException extends RuntimeException {
    public CollabTableException(String message) { super(message); }
    public CollabTableException(String message, Throwable cause) { super(message, cause); }
}