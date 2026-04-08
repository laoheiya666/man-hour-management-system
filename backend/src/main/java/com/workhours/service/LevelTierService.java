package com.workhours.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.workhours.common.BusinessException;
import com.workhours.entity.LevelTier;
import com.workhours.mapper.LevelTierMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class LevelTierService {

    private final LevelTierMapper levelTierMapper;

    public List<LevelTier> listAllOrdered() {
        return levelTierMapper.selectList(
                new LambdaQueryWrapper<LevelTier>().orderByAsc(LevelTier::getSortOrder).orderByAsc(LevelTier::getId));
    }

    /** 按用户当前等级分映射头衔（区间由配置表决定） */
    public String labelForUserScore(Integer score) {
        int s = score != null ? Math.max(0, Math.min(100, score)) : 0;
        for (LevelTier t : listAllOrdered()) {
            if (s >= t.getBandMin() && s <= t.getBandMax()) {
                return t.getLabel();
            }
        }
        return "未分级";
    }

    /**
     * 项目「等级下限」展示：与某档 band_min 一致时带头衔名，否则仅显示分数。
     */
    public String describeProjectRequirement(Integer levelLimit) {
        if (levelLimit == null) {
            return "—";
        }
        for (LevelTier t : listAllOrdered()) {
            if (levelLimit.equals(t.getBandMin())) {
                return t.getLabel() + "（用户分数 " + t.getBandMin() + "–" + t.getBandMax() + "，本项目最低分 " + levelLimit + "）";
            }
        }
        return "最低分 " + levelLimit;
    }

    public Map<String, Object> toVo(LevelTier t) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", t.getId());
        m.put("sortOrder", t.getSortOrder());
        m.put("label", t.getLabel());
        m.put("bandMin", t.getBandMin());
        m.put("bandMax", t.getBandMax());
        return m;
    }

    @Transactional
    public LevelTier create(Integer sortOrder, String label, Integer bandMin, Integer bandMax) {
        validateTier(label, bandMin, bandMax, null);
        LevelTier t = new LevelTier();
        t.setSortOrder(sortOrder != null ? sortOrder : 0);
        t.setLabel(label.trim());
        t.setBandMin(bandMin);
        t.setBandMax(bandMax);
        levelTierMapper.insert(t);
        return t;
    }

    @Transactional
    public LevelTier update(Long id, Integer sortOrder, String label, Integer bandMin, Integer bandMax) {
        LevelTier t = levelTierMapper.selectById(id);
        if (t == null) {
            throw new BusinessException("等级档不存在");
        }
        validateTier(label, bandMin, bandMax, id);
        if (sortOrder != null) {
            t.setSortOrder(sortOrder);
        }
        if (label != null) {
            t.setLabel(label.trim());
        }
        t.setBandMin(bandMin);
        t.setBandMax(bandMax);
        levelTierMapper.updateById(t);
        return t;
    }

    @Transactional
    public void delete(Long id) {
        if (levelTierMapper.selectById(id) == null) {
            throw new BusinessException("等级档不存在");
        }
        levelTierMapper.deleteById(id);
    }

    private void validateTier(String label, Integer bandMin, Integer bandMax, Long excludeId) {
        if (label == null || label.isBlank()) {
            throw new BusinessException("头衔名称不能为空");
        }
        if (bandMin == null || bandMax == null) {
            throw new BusinessException("分数区间不能为空");
        }
        if (bandMin < 0 || bandMax > 100 || bandMin > bandMax) {
            throw new BusinessException("分数区间须在 0–100 且下限不大于上限");
        }
        LambdaQueryWrapper<LevelTier> q = new LambdaQueryWrapper<LevelTier>().eq(LevelTier::getBandMin, bandMin);
        if (excludeId != null) {
            q.ne(LevelTier::getId, excludeId);
        }
        Long c = levelTierMapper.selectCount(q);
        if (c != null && c > 0) {
            throw new BusinessException("已存在相同「项目最低分」档位（band_min=" + bandMin + "），请调整区间");
        }
    }
}
