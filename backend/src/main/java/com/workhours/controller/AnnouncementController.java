package com.workhours.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.workhours.common.R;
import com.workhours.dto.AnnouncementAttachmentPayload;
import com.workhours.entity.Announcement;
import com.workhours.service.AnnouncementService;
import com.workhours.util.CurrentUser;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/announcements")
@RequiredArgsConstructor
public class AnnouncementController {

    private final AnnouncementService announcementService;

    @GetMapping
    public R<Map<String, Object>> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "15") int size,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Boolean mandatory,
            @RequestParam(defaultValue = "false") boolean withStats
    ) {
        Page<Announcement> p = announcementService.page(page, size, keyword, mandatory);
        Map<String, Object> res = new HashMap<>();
        res.put("records", p.getRecords().stream().map(a -> toVo(a, withStats)).collect(Collectors.toList()));
        res.put("total", p.getTotal());
        res.put("content", res.get("records"));
        return R.ok(res);
    }

    @GetMapping("/mandatory-check")
    public R<Map<String, Object>> mandatoryCheck() {
        return R.ok(announcementService.mandatoryCheck(CurrentUser.id()));
    }

    @GetMapping("/{id}")
    public R<Map<String, Object>> getOne(@PathVariable Long id) {
        Announcement a = announcementService.get(id);
        if (a == null) {
            return R.fail("公告不存在");
        }
        return R.ok(toVo(a, true));
    }

    @PostMapping("/{id}/view")
    public R<Void> view(@PathVariable Long id) {
        announcementService.recordView(CurrentUser.id(), id);
        return R.ok();
    }

    @PostMapping("/{id}/read")
    public R<Void> read(@PathVariable Long id) {
        announcementService.markRead(CurrentUser.id(), id);
        return R.ok();
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> create(@RequestBody AnnBody body) {
        Announcement a = announcementService.save(
                body.getTitle(), body.getContent(), body.getMandatory(),
                body.getPinned(), body.getSortLevel(), body.getRequireConfirm(), body.getAttachments());
        return R.ok(toVo(a, true));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> update(@PathVariable Long id, @RequestBody AnnBody body) {
        Announcement a = announcementService.update(
                id, body.getTitle(), body.getContent(), body.getMandatory(),
                body.getPinned(), body.getSortLevel(), body.getRequireConfirm(), body.getAttachments());
        if (a == null) {
            return R.fail("公告不存在");
        }
        return R.ok(toVo(a, true));
    }

    @GetMapping("/{id}/stats")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> stats(@PathVariable Long id) {
        return R.ok(announcementService.stats(id));
    }

    @GetMapping("/{id}/readers")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> readers(
            @PathVariable Long id,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "15") int size
    ) {
        Page<Map<String, Object>> p = announcementService.readerPage(id, page, size);
        Map<String, Object> res = new HashMap<>();
        res.put("records", p.getRecords());
        res.put("content", p.getRecords());
        res.put("total", p.getTotal());
        return R.ok(res);
    }

    private Map<String, Object> toVo(Announcement a, boolean withStats) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", a.getId());
        m.put("title", a.getTitle());
        m.put("content", a.getContent());
        m.put("mandatory", a.getMandatory());
        m.put("pinned", a.getPinned());
        m.put("sortLevel", a.getSortLevel());
        m.put("requireConfirm", a.getRequireConfirm());
        m.put("updateTime", a.getUpdateTime());
        m.put("attachments", announcementService.attachmentVoList(a));
        if (withStats) {
            m.put("stats", announcementService.stats(a.getId()));
        }
        return m;
    }

    @Data
    public static class AnnBody {
        private String title;
        private String content;
        private Boolean mandatory;
        private Boolean pinned;
        private Integer sortLevel;
        private Boolean requireConfirm;
        /** 新建可传 null；更新时 null 表示不修改已有附件，空列表表示清空 */
        private List<AnnouncementAttachmentPayload> attachments;
    }
}
