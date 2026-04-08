package com.workhours.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.workhours.common.BusinessException;
import com.workhours.entity.ProjectCategory;
import com.workhours.mapper.ProjectCategoryMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ProjectCategoryService {

    private final ProjectCategoryMapper projectCategoryMapper;

    public Map<String, Object> toVo(ProjectCategory c) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", c.getId());
        m.put("name", c.getName());
        m.put("defaultStdHours", c.getDefaultStdHours());
        m.put("sortOrder", c.getSortOrder());
        m.put("isOther", c.getIsOther());
        return m;
    }

    public Page<ProjectCategory> page(int page, int size, String keyword) {
        LambdaQueryWrapper<ProjectCategory> q = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            q.like(ProjectCategory::getName, keyword);
        }
        q.orderByAsc(ProjectCategory::getSortOrder).orderByAsc(ProjectCategory::getId);
        return projectCategoryMapper.selectPage(new Page<>(page, size), q);
    }

    public java.util.List<ProjectCategory> listAll() {
        return projectCategoryMapper.selectList(
                new LambdaQueryWrapper<ProjectCategory>().orderByAsc(ProjectCategory::getSortOrder).orderByAsc(ProjectCategory::getId));
    }

    @Transactional
    public void ensureDefaults() {
        Long n = projectCategoryMapper.selectCount(new LambdaQueryWrapper<>());
        if (n != null && n > 0) {
            return;
        }
        ProjectCategory other = new ProjectCategory();
        other.setName("其他项目");
        other.setDefaultStdHours(BigDecimal.ZERO);
        other.setSortOrder(0);
        other.setIsOther(true);
        projectCategoryMapper.insert(other);

        String[] names = {"研发项目", "运维保障", "测试验收", "产品规划"};
        BigDecimal[] hours = {new BigDecimal("40"), new BigDecimal("32"), new BigDecimal("24"), new BigDecimal("16")};
        for (int i = 0; i < names.length; i++) {
            ProjectCategory c = new ProjectCategory();
            c.setName(names[i]);
            c.setDefaultStdHours(hours[i]);
            c.setSortOrder(i + 1);
            c.setIsOther(false);
            projectCategoryMapper.insert(c);
        }
    }

    @Transactional
    public ProjectCategory create(String name, BigDecimal defaultStdHours, Integer sortOrder, Boolean isOther) {
        Long c = projectCategoryMapper.selectCount(new LambdaQueryWrapper<ProjectCategory>().eq(ProjectCategory::getName, name));
        if (c != null && c > 0) {
            throw new BusinessException("分类名称已存在");
        }
        ProjectCategory e = new ProjectCategory();
        e.setName(name.trim());
        e.setDefaultStdHours(defaultStdHours != null ? defaultStdHours : BigDecimal.ZERO);
        e.setSortOrder(sortOrder != null ? sortOrder : 0);
        e.setIsOther(Boolean.TRUE.equals(isOther));
        projectCategoryMapper.insert(e);
        return e;
    }

    @Transactional
    public ProjectCategory update(Long id, String name, BigDecimal defaultStdHours, Integer sortOrder, Boolean isOther) {
        ProjectCategory e = projectCategoryMapper.selectById(id);
        if (e == null) {
            throw new BusinessException("分类不存在");
        }
        if (name != null && !name.isBlank()) {
            e.setName(name.trim());
        }
        if (defaultStdHours != null) {
            e.setDefaultStdHours(defaultStdHours);
        }
        if (sortOrder != null) {
            e.setSortOrder(sortOrder);
        }
        if (isOther != null) {
            e.setIsOther(isOther);
        }
        projectCategoryMapper.updateById(e);
        return e;
    }

    @Transactional
    public void delete(Long id) {
        projectCategoryMapper.deleteById(id);
    }
}
