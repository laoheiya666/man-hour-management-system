package com.workhours.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.workhours.common.BusinessException;
import com.workhours.constant.TaskStatus;
import com.workhours.entity.FileStorageDedup;
import com.workhours.entity.Project;
import com.workhours.entity.ProjectCategory;
import com.workhours.entity.ProjectFile;
import com.workhours.entity.Task;
import com.workhours.mapper.FileStorageDedupMapper;
import com.workhours.mapper.ProjectCategoryMapper;
import com.workhours.mapper.ProjectFileMapper;
import com.workhours.mapper.ProjectMapper;
import com.workhours.mapper.TaskMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ProjectService {

    /**
     * 项目「仍被占用」：存在任务且状态非已过期、非已取消。过期或撤回后视为可再次分配（列表显示未分配）。
     */
    private static final String SQL_PROJECT_HAS_ACTIVE_TASK =
            "EXISTS (SELECT 1 FROM tasks t WHERE t.project_id = projects.id AND t.status NOT IN ('"
                    + TaskStatus.EXPIRED + "','" + TaskStatus.CANCELLED + "'))";

    private final ProjectMapper projectMapper;
    private final ProjectCategoryMapper projectCategoryMapper;
    private final ProjectFileMapper projectFileMapper;
    private final FileStorageDedupMapper fileStorageDedupMapper;
    private final FileStorageService fileStorageService;
    private final LevelTierService levelTierService;
    private final TaskMapper taskMapper;

    public Map<String, Object> toVo(Project p) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", p.getId());
        m.put("name", p.getTitle());
        m.put("title", p.getTitle());
        m.put("code", p.getCategory());
        m.put("category", p.getCategory());
        m.put("categoryId", p.getCategoryId());
        if (p.getCategoryId() != null) {
            ProjectCategory c = projectCategoryMapper.selectById(p.getCategoryId());
            if (c != null) {
                m.put("categoryName", c.getName());
                m.put("categoryIsOther", c.getIsOther());
            }
        }
        m.put("noFilesConfirmed", p.getNoFilesConfirmed() != null && p.getNoFilesConfirmed());
        long attachmentCount = projectFileMapper.selectCount(
                new LambdaQueryWrapper<ProjectFile>().eq(ProjectFile::getProjectId, p.getId()));
        m.put("attachmentCount", attachmentCount);
        m.put("hasAttachments", attachmentCount > 0);
        m.put("description", p.getContent());
        m.put("content", p.getContent());
        m.put("levelLimit", p.getLevelLimit());
        m.put("levelLimitLabel", levelTierService.describeProjectRequirement(p.getLevelLimit()));
        m.put("stdWorkHour", p.getStdWorkHour());
        m.put("lastCompletedWorkHours", p.getLastCompletedWorkHours());
        long taskCount = taskMapper.selectCount(
                new LambdaQueryWrapper<Task>().eq(Task::getProjectId, p.getId()));
        long activeTaskCount = taskMapper.selectCount(
                new LambdaQueryWrapper<Task>()
                        .eq(Task::getProjectId, p.getId())
                        .notIn(Task::getStatus, TaskStatus.EXPIRED, TaskStatus.CANCELLED));
        m.put("taskCount", taskCount);
        m.put("hasAssignedTask", activeTaskCount > 0);
        m.put("assignmentStatus", activeTaskCount > 0 ? "ASSIGNED" : "UNASSIGNED");
        m.put("assignmentLabel", activeTaskCount > 0 ? "已分配" : "未分配");
        m.put("status", "ACTIVE");
        m.put("createdBy", p.getCreatedBy());
        m.put("createdAt", p.getCreatedAt());
        m.put("updatedAt", p.getUpdatedAt());
        return m;
    }

    public Map<String, Object> toVoWithFiles(Project p) {
        Map<String, Object> m = toVo(p);
        List<ProjectFile> files = projectFileMapper.selectList(
                new LambdaQueryWrapper<ProjectFile>().eq(ProjectFile::getProjectId, p.getId()).orderByAsc(ProjectFile::getId));
        m.put("attachments", files.stream().map(this::fileToVo).toList());
        return m;
    }

    private Map<String, Object> fileToVo(ProjectFile f) {
        Map<String, Object> x = new HashMap<>();
        x.put("id", f.getId());
        x.put("fileHash", f.getFileHash());
        x.put("objectKey", f.getObjectKey());
        x.put("originalName", f.getOriginalName());
        x.put("url", fileStorageService.publicUrl(f.getObjectKey()));
        return x;
    }

    public void applyMap(Project p, Map<String, Object> body) {
        if (body == null) {
            return;
        }
        if (body.containsKey("name")) {
            p.setTitle(String.valueOf(body.get("name")));
        }
        if (body.containsKey("title")) {
            p.setTitle(String.valueOf(body.get("title")));
        }
        if (body.containsKey("code")) {
            p.setCategory(body.get("code") != null ? String.valueOf(body.get("code")) : null);
        }
        if (body.containsKey("category")) {
            p.setCategory(body.get("category") != null ? String.valueOf(body.get("category")) : null);
        }
        if (body.containsKey("categoryId")) {
            Object v = body.get("categoryId");
            p.setCategoryId(v == null ? null : ((Number) v).longValue());
        }
        if (body.containsKey("noFilesConfirmed")) {
            p.setNoFilesConfirmed(Boolean.TRUE.equals(body.get("noFilesConfirmed")));
        }
        if (body.containsKey("description")) {
            p.setContent(body.get("description") != null ? String.valueOf(body.get("description")) : null);
        }
        if (body.containsKey("content")) {
            p.setContent(body.get("content") != null ? String.valueOf(body.get("content")) : null);
        }
        if (body.containsKey("levelLimit")) {
            p.setLevelLimit(((Number) body.get("levelLimit")).intValue());
        }
        if (body.containsKey("stdWorkHour")) {
            p.setStdWorkHour(new BigDecimal(body.get("stdWorkHour").toString()));
        }
    }

    private void resolveCategoryStd(Project p, Map<String, Object> body, boolean creating) {
        if (p.getCategoryId() == null) {
            return;
        }
        ProjectCategory cat = projectCategoryMapper.selectById(p.getCategoryId());
        if (cat == null) {
            throw new BusinessException("项目分类不存在");
        }
        p.setCategory(cat.getName());
        boolean stdInBody = body != null && body.containsKey("stdWorkHour");
        if (creating && !stdInBody) {
            p.setStdWorkHour(cat.getDefaultStdHours() != null ? cat.getDefaultStdHours() : BigDecimal.ZERO);
        }
        if (!creating && body != null && body.containsKey("categoryId") && !stdInBody) {
            p.setStdWorkHour(cat.getDefaultStdHours() != null ? cat.getDefaultStdHours() : BigDecimal.ZERO);
        }
    }

    @SuppressWarnings("unchecked")
    private void syncProjectFiles(Long projectId, Map<String, Object> body) {
        if (body == null || !body.containsKey("attachments")) {
            return;
        }
        Object raw = body.get("attachments");
        projectFileMapper.delete(new LambdaQueryWrapper<ProjectFile>().eq(ProjectFile::getProjectId, projectId));
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            return;
        }
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> mm)) {
                continue;
            }
            Object h = mm.get("fileHash") != null ? mm.get("fileHash") : mm.get("hash");
            FileStorageDedup dedup = null;
            if (h != null) {
                dedup = fileStorageDedupMapper.selectById(String.valueOf(h));
            }
            if (dedup == null && mm.get("objectKey") != null) {
                dedup = fileStorageDedupMapper.selectOne(
                        new LambdaQueryWrapper<FileStorageDedup>()
                                .eq(FileStorageDedup::getObjectKey, String.valueOf(mm.get("objectKey"))));
            }
            if (dedup == null) {
                continue;
            }
            String orig = mm.get("originalName") != null ? String.valueOf(mm.get("originalName")) : "";
            long sz = 0L;
            if (mm.get("size") instanceof Number n) {
                sz = n.longValue();
            }
            ProjectFile pf = new ProjectFile();
            pf.setProjectId(projectId);
            pf.setFileHash(dedup.getFileHash());
            pf.setObjectKey(dedup.getObjectKey());
            pf.setOriginalName(orig);
            pf.setFileSize(sz);
            pf.setCreatedAt(LocalDateTime.now());
            projectFileMapper.insert(pf);
        }
    }

    public Page<Project> page(
            int page,
            int size,
            String keyword,
            Long categoryId,
            Integer levelMin,
            Integer levelMax,
            LocalDateTime createdFrom,
            LocalDateTime createdTo,
            String sortBy,
            String sortOrder,
            String assignmentStatus
    ) {
        LambdaQueryWrapper<Project> q = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            q.and(w -> w.like(Project::getTitle, keyword).or().like(Project::getCategory, keyword));
        }
        if (categoryId != null) {
            q.eq(Project::getCategoryId, categoryId);
        }
        if (levelMin != null) {
            q.ge(Project::getLevelLimit, levelMin);
        }
        if (levelMax != null) {
            q.le(Project::getLevelLimit, levelMax);
        }
        if (createdFrom != null) {
            q.ge(Project::getCreatedAt, createdFrom);
        }
        if (createdTo != null) {
            q.le(Project::getCreatedAt, createdTo);
        }
        if (assignmentStatus != null && !assignmentStatus.isBlank()) {
            String ast = assignmentStatus.trim().toUpperCase();
            if ("UNASSIGNED".equals(ast)) {
                q.apply("NOT " + SQL_PROJECT_HAS_ACTIVE_TASK);
            } else if ("ASSIGNED".equals(ast)) {
                q.apply(SQL_PROJECT_HAS_ACTIVE_TASK);
            }
        }
        applySort(q, sortBy, sortOrder);
        return projectMapper.selectPage(new Page<>(page, size), q);
    }

    /**
     * 白名单排序：levelLimit、stdWorkHour、createdAt、updatedAt、assignmentStatus；未指定时未分配在前、同档按 id 降序。
     */
    private void applySort(LambdaQueryWrapper<Project> q, String sortBy, String sortOrder) {
        boolean asc = sortOrder != null && "asc".equalsIgnoreCase(sortOrder.trim());
        if (sortBy == null || sortBy.isBlank()) {
            q.last("ORDER BY " + SQL_PROJECT_HAS_ACTIVE_TASK + " ASC, projects.id DESC");
            return;
        }
        String key = sortBy.trim();
        switch (key) {
            case "levelLimit" -> {
                if (asc) {
                    q.orderByAsc(Project::getLevelLimit);
                } else {
                    q.orderByDesc(Project::getLevelLimit);
                }
            }
            case "stdWorkHour" -> {
                if (asc) {
                    q.orderByAsc(Project::getStdWorkHour);
                } else {
                    q.orderByDesc(Project::getStdWorkHour);
                }
            }
            case "lastCompletedWorkHours" -> {
                if (asc) {
                    q.orderByAsc(Project::getLastCompletedWorkHours);
                } else {
                    q.orderByDesc(Project::getLastCompletedWorkHours);
                }
            }
            case "createdAt" -> {
                if (asc) {
                    q.orderByAsc(Project::getCreatedAt);
                } else {
                    q.orderByDesc(Project::getCreatedAt);
                }
            }
            case "updatedAt" -> {
                if (asc) {
                    q.orderByAsc(Project::getUpdatedAt);
                } else {
                    q.orderByDesc(Project::getUpdatedAt);
                }
            }
            case "assignmentStatus" -> {
                /* ASC：未分配在前；DESC：已分配在前 */
                String dir = asc ? "ASC" : "DESC";
                q.last("ORDER BY " + SQL_PROJECT_HAS_ACTIVE_TASK + " " + dir + ", projects.id DESC");
                return;
            }
            default -> {
                q.orderByDesc(Project::getId);
                return;
            }
        }
        q.orderByDesc(Project::getId);
    }

    public Project get(Long id) {
        Project p = projectMapper.selectById(id);
        if (p == null) {
            throw new BusinessException("项目不存在");
        }
        return p;
    }

    @Transactional
    public Project create(Map<String, Object> body, Long createdBy) {
        Project p = new Project();
        applyMap(p, body);
        resolveCategoryStd(p, body, true);
        if (p.getTitle() == null || p.getTitle().isBlank()) {
            throw new BusinessException("标题必填");
        }
        if (p.getStdWorkHour() == null) {
            p.setStdWorkHour(BigDecimal.ZERO);
        }
        if (p.getStdWorkHour().compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException("标准工时不能为负数，最低为 0");
        }
        if (p.getLevelLimit() == null) {
            p.setLevelLimit(0);
        }
        if (p.getNoFilesConfirmed() == null) {
            p.setNoFilesConfirmed(false);
        }
        p.setCreatedBy(createdBy);
        projectMapper.insert(p);
        syncProjectFiles(p.getId(), body);
        return p;
    }

    @Transactional
    public Project update(Long id, Map<String, Object> body) {
        Project p = get(id);
        long activeTaskCount =
                taskMapper.selectCount(
                        new LambdaQueryWrapper<Task>()
                                .eq(Task::getProjectId, id)
                                .notIn(Task::getStatus, TaskStatus.EXPIRED, TaskStatus.CANCELLED));
        if (activeTaskCount > 0) {
            throw new BusinessException("项目已分配任务，不可编辑；入账工时请通过「工时协商中心」处理");
        }
        applyMap(p, body);
        resolveCategoryStd(p, body, false);
        projectMapper.updateById(p);
        if (body != null && body.containsKey("attachments")) {
            syncProjectFiles(id, body);
        }
        return p;
    }

    @Transactional
    public void delete(Long id) {
        projectFileMapper.delete(new LambdaQueryWrapper<ProjectFile>().eq(ProjectFile::getProjectId, id));
        projectMapper.deleteById(id);
    }
}
