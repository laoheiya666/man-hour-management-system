package com.workhours.common;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BusinessException.class)
    @ResponseStatus(HttpStatus.OK)
    public R<Void> handleBiz(BusinessException e) {
        return R.fail(e.getMessage());
    }

    @ExceptionHandler(AccessDeniedException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public R<Void> handleAccess(AccessDeniedException e) {
        return R.fail(403, "无权限");
    }

    /**
     * 未匹配任何 Controller（常见：用 GET 访问了仅支持 POST 的接口，或路径与后端版本不一致）。
     * 原消息形如 “No static resource api/tasks/53/remind.” 易误解，此处改为中文说明。
     */
    @ExceptionHandler(NoResourceFoundException.class)
    @ResponseStatus(HttpStatus.OK)
    public R<Void> handleNoResource(NoResourceFoundException e) {
        String path = e.getResourcePath();
        String hint =
                "接口不存在或 HTTP 方法不对。任务相关子路径（如 /remind、/withdraw）仅支持 POST，请用前端按钮或 POST 调用；并确认后端已重新编译并重启。";
        if (path != null && (path.contains("/remind") || path.contains("/withdraw") || path.contains("/attach-admin"))) {
            return R.fail(404, hint + "（路径：" + path + "）");
        }
        return R.fail(404, "请求的资源不存在：" + (path != null ? path : ""));
    }

    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.OK)
    public R<Void> handleOther(Exception e) {
        e.printStackTrace();
        return R.fail(e.getMessage() != null ? e.getMessage() : "服务器错误");
    }
}
