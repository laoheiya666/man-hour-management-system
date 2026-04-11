package com.workhours.common;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.sql.SQLIntegrityConstraintViolationException;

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
        R<Void> constraint = resolveSqlIntegrityOrDuplicate(e);
        if (constraint != null) {
            return constraint;
        }
        e.printStackTrace();
        return R.fail(e.getMessage() != null ? e.getMessage() : "服务器错误");
    }

    /**
     * 外键、唯一键等约束失败时返回中文说明（避免把 MyBatis/SQL 堆栈透传给前端）。
     */
    static R<Void> resolveSqlIntegrityOrDuplicate(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof SQLIntegrityConstraintViolationException ex) {
                return R.fail(mapConstraintMessage(ex.getMessage()));
            }
        }
        return null;
    }

    private static String mapConstraintMessage(String raw) {
        if (raw == null || raw.isBlank()) {
            return "无法完成操作：数据仍被其它记录引用或违反约束，请先检查关联数据后再试。";
        }
        if (raw.contains("Duplicate entry") || raw.contains("Duplicate key") || raw.contains("UK_")
                || raw.contains("uk_")) {
            return "数据已存在或违反唯一约束，请检查是否重复提交或与其它记录冲突。";
        }
        if (raw.contains("fk_task_proj")) {
            return "无法删除该项目：仍存在关联任务或其它依赖数据，请先处理任务后再删除。";
        }
        if (raw.contains("fk_proj_cat")) {
            return "无法删除该分类：仍有项目引用此分类，请先修改项目分类后再删除。";
        }
        if (raw.contains("fk_proj_user")) {
            return "无法删除该用户：仍存在其创建的项目，请先转移或删除相关项目。";
        }
        if (raw.contains("fk_task_user")) {
            return "无法删除该用户：仍存在分配给TA的任务，请先处理任务后再删除。";
        }
        if (raw.contains("fk_wl_task")
                || raw.contains("fk_wl_user")
                || raw.contains("fk_wha_task")
                || raw.contains("fk_wha_user")
                || raw.contains("fk_wha_creator")) {
            return "无法删除：仍存在关联的工时记录或工时协商单，请先处理后再删除。";
        }
        if (raw.contains("fk_post_user")
                || raw.contains("fk_c_user")
                || raw.contains("fk_pv_user")
                || raw.contains("fk_pl_user")
                || raw.contains("fk_pfav_user")) {
            return "无法删除该用户：仍存在论坛帖子、评论或互动记录，请先处理后再删除。";
        }
        if (raw.contains("fk_uar_user")) {
            return "无法删除该用户：仍存在公告阅读等关联记录，请先处理后再删除。";
        }
        if (raw.contains("fk_notif_user")) {
            return "无法删除该用户：仍存在通知记录，请先处理后再删除。";
        }
        if (raw.contains("FOREIGN KEY")) {
            return "无法完成操作：数据仍被其它记录引用，请先解除关联后再试。";
        }
        return "无法完成操作：数据仍被其它记录引用或违反约束，请先检查关联数据后再试。";
    }
}
