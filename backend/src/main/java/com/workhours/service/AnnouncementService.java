package com.workhours.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.workhours.dto.AnnouncementUserReadRow;
import com.workhours.entity.Announcement;
import com.workhours.mapper.AnnouncementMapper;
import com.workhours.mapper.UserAnnouncementReadMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AnnouncementService {

    private final AnnouncementMapper announcementMapper;
    private final UserAnnouncementReadMapper userAnnouncementReadMapper;
    private final JdbcTemplate jdbcTemplate;

    public Page<Announcement> page(int page, int size, String keyword, Boolean mandatory) {
        LambdaQueryWrapper<Announcement> q = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            q.and(w -> w.like(Announcement::getTitle, keyword).or().like(Announcement::getContent, keyword));
        }
        if (mandatory != null) {
            q.eq(Announcement::getMandatory, mandatory);
        }
        q.orderByDesc(Announcement::getPinned)
                .orderByDesc(Announcement::getSortLevel)
                .orderByDesc(Announcement::getUpdateTime);
        return announcementMapper.selectPage(new Page<>(page, size), q);
    }

    @Transactional
    public Announcement save(String title, String content, Boolean mandatory,
                             Boolean pinned, Integer sortLevel, Boolean requireConfirm) {
        Announcement a = new Announcement();
        a.setTitle(title);
        a.setContent(content);
        a.setMandatory(mandatory != null ? mandatory : true);
        a.setPinned(pinned != null && pinned);
        a.setSortLevel(sortLevel != null ? sortLevel : 0);
        a.setRequireConfirm(requireConfirm != null ? requireConfirm : true);
        announcementMapper.insert(a);
        if (Boolean.TRUE.equals(a.getPinned())) {
            clearOtherPins(a.getId());
        }
        return a;
    }

    @Transactional
    public Announcement update(Long id, String title, String content, Boolean mandatory,
                               Boolean pinned, Integer sortLevel, Boolean requireConfirm) {
        Announcement a = announcementMapper.selectById(id);
        if (a == null) {
            return null;
        }
        a.setTitle(title);
        a.setContent(content);
        if (mandatory != null) {
            a.setMandatory(mandatory);
        }
        if (pinned != null) {
            a.setPinned(pinned);
        }
        if (sortLevel != null) {
            a.setSortLevel(sortLevel);
        }
        if (requireConfirm != null) {
            a.setRequireConfirm(requireConfirm);
        }
        announcementMapper.updateById(a);
        if (Boolean.TRUE.equals(a.getPinned())) {
            clearOtherPins(a.getId());
        }
        return announcementMapper.selectById(id);
    }

    private void clearOtherPins(Long keepId) {
        jdbcTemplate.update("UPDATE announcements SET is_pinned = 0 WHERE id <> ?", keepId);
    }

    public Announcement get(Long id) {
        return announcementMapper.selectById(id);
    }

    private List<Announcement> listMandatoryOrdered() {
        return announcementMapper.selectList(
                new LambdaQueryWrapper<Announcement>()
                        .eq(Announcement::getMandatory, true)
                        .orderByDesc(Announcement::getPinned)
                        .orderByDesc(Announcement::getSortLevel)
                        .orderByDesc(Announcement::getUpdateTime)
                        .orderByDesc(Announcement::getId));
    }

    private boolean isSatisfied(Long userId, Announcement a) {
        AnnouncementUserReadRow st = userAnnouncementReadMapper.selectState(userId, a.getId());
        boolean require = a.getRequireConfirm() == null || Boolean.TRUE.equals(a.getRequireConfirm());
        if (require) {
            if (st == null) {
                return false;
            }
            // 新字段 confirmed_at；历史数据仅有 read_at 的视为已确认，避免升级后全员被挡在门外
            return st.getConfirmedAt() != null || st.getReadAt() != null;
        }
        if (st == null) {
            return false;
        }
        int vc = st.getViewCount() != null ? st.getViewCount() : 0;
        return vc > 0 || st.getConfirmedAt() != null || st.getReadAt() != null;
    }

    public Announcement firstBlockingMandatory(Long userId) {
        for (Announcement a : listMandatoryOrdered()) {
            if (!isSatisfied(userId, a)) {
                return a;
            }
        }
        return null;
    }

    public boolean hasMandatoryUnread(Long userId) {
        return firstBlockingMandatory(userId) != null;
    }

    public Map<String, Object> mandatoryCheck(Long userId) {
        Map<String, Object> m = new HashMap<>();
        Announcement block = firstBlockingMandatory(userId);
        m.put("mustRead", block != null);
        if (block != null) {
            Map<String, Object> brief = new HashMap<>();
            brief.put("id", block.getId());
            brief.put("title", block.getTitle());
            brief.put("pinned", block.getPinned());
            brief.put("sortLevel", block.getSortLevel());
            m.put("blocking", brief);
        } else {
            m.put("blocking", null);
        }
        return m;
    }

    @Transactional
    public void markRead(Long userId, Long announcementId) {
        userAnnouncementReadMapper.confirmRead(userId, announcementId);
    }

    @Transactional
    public void recordView(Long userId, Long announcementId) {
        userAnnouncementReadMapper.recordView(userId, announcementId);
    }

    public Map<String, Object> stats(Long announcementId) {
        Map<String, Object> m = new HashMap<>();
        Integer sumViews = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(IFNULL(view_count,0)),0) FROM user_announcement_reads WHERE announcement_id = ?",
                Integer.class, announcementId);
        Integer uv = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user_announcement_reads WHERE announcement_id = ? AND IFNULL(view_count,0) > 0",
                Integer.class, announcementId);
        Integer confirmed = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user_announcement_reads WHERE announcement_id = ? AND confirmed_at IS NOT NULL",
                Integer.class, announcementId);
        m.put("totalViewEvents", sumViews != null ? sumViews : 0);
        m.put("uniqueViewers", uv != null ? uv : 0);
        m.put("confirmedReaders", confirmed != null ? confirmed : 0);
        return m;
    }

    public Page<Map<String, Object>> readerPage(long announcementId, int page, int size) {
        int offset = (page - 1) * size;
        String sql = """
                SELECT u.username AS username, u.id AS userId,
                       r.view_count AS viewCount, r.read_at AS readAt,
                       r.last_view_at AS lastViewAt, r.confirmed_at AS confirmedAt
                FROM user_announcement_reads r
                JOIN users u ON u.id = r.user_id
                WHERE r.announcement_id = ?
                ORDER BY r.last_view_at DESC
                LIMIT ? OFFSET ?
                """;
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, announcementId, size, offset);
        Long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user_announcement_reads WHERE announcement_id = ?",
                Long.class, announcementId);
        Page<Map<String, Object>> p = new Page<>(page, size);
        p.setTotal(total != null ? total : 0L);
        p.setRecords(rows);
        return p;
    }
}
