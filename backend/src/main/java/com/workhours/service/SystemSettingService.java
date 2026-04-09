package com.workhours.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.workhours.common.BusinessException;
import com.workhours.constant.Roles;
import com.workhours.constant.TaskStatus;
import com.workhours.entity.SysSetting;
import com.workhours.entity.User;
import com.workhours.mapper.SysSettingMapper;
import com.workhours.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.LinkedHashSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class SystemSettingService {

    public static final String KEY_TASK_DEFAULT_SUBMIT_DEADLINE_TIME = "task.defaultSubmitDeadlineTime";
    public static final String KEY_TASK_STATUS_UI = "task.statusUi";
    public static final String KEY_PROJECT_ASSIGNMENT_UI = "project.assignmentUi";
    /** 简版 Excel 导出列（JSON 字符串数组，键见 WorkHourExcelExportService） */
    public static final String KEY_WORK_HOUR_SIMPLE_EXPORT_COLUMNS = "workHour.simpleExportColumns";
    /**
     * 管理端「工时记录」导出<strong>简版</strong>是否在表格上方附加汇总统计（true/false，默认开启）。
     * 员工「我的工时」导出汇总在个人资料 per-user 字段 {@code users.work_hour_export_summary}。
     */
    public static final String KEY_WORK_HOUR_EXPORT_SUMMARY = "workHour.exportSummary";

    /** 管理端「工时记录」导出<strong>完整版</strong>是否附加汇总统计；与简版独立。 */
    public static final String KEY_WORK_HOUR_EXPORT_SUMMARY_FULL = "workHour.exportSummaryFull";

    /** 论坛/帖子详情评论框：随机占位提示语（JSON 字符串数组，在管理端「系统设置」维护） */
    public static final String KEY_FORUM_COMMENT_PLACEHOLDERS = "forum.commentPlaceholders";

    /**
     * 任务状态展示：order 决定列表排序优先级（前项优先）；colors 为 #RRGGBB。
     */
    public static final String DEFAULT_TASK_STATUS_UI_JSON = "{\"order\":[\"PENDING_ACCEPT\",\"REJECT_PENDING\",\"IN_PROGRESS\",\"PENDING_REVIEW\",\"SENT_BACK\",\"EXPIRED\",\"COMPLETED\",\"CANCELLED\"],\"colors\":{\"PENDING_ACCEPT\":\"#f56c6c\",\"REJECT_PENDING\":\"#e6a23c\",\"IN_PROGRESS\":\"#409eff\",\"PENDING_REVIEW\":\"#67c23a\",\"SENT_BACK\":\"#e6a23c\",\"EXPIRED\":\"#a16207\",\"COMPLETED\":\"#67c23a\",\"CANCELLED\":\"#909399\"}}";

    public static final String DEFAULT_PROJECT_ASSIGNMENT_UI_JSON = "{\"colors\":{\"ASSIGNED\":\"#409eff\",\"UNASSIGNED\":\"#f56c6c\"}}";

    public static final String DEFAULT_WORK_HOUR_SIMPLE_EXPORT_COLUMNS_JSON =
            "[\"seq\",\"taskId\",\"taskTitle\",\"projectTitle\",\"stdWorkHourAssign\",\"negotiationBaselineHours\",\"projectSettlementWorkHours\",\"projectCreatedAt\",\"taskAssignedAt\",\"assignee\",\"reworkCount\",\"initialWorkHours\",\"remark\"]";

    public static final String DEFAULT_FORUM_COMMENT_PLACEHOLDERS_JSON = "["
            + "\"轻轻敲醒沉睡的心灵，让我看看你的点评\","
            + "\"哎呦，不错哦，发条评论吧\","
            + "\"有话好好说，评论区见真章\","
            + "\"理性讨论，友善发言\","
            + "\"留下你的想法，一起交流\","
            + "\"别急，先把观点说清楚\","
            + "\"点个赞不够？再说两句\","
            + "\"来都来了，评论一句再走\","
            + "\"你的看法，大家都想听\","
            + "\"好帖配好评论，等你来补全\""
            + "]";

    private static final Set<String> WORK_HOUR_EXPORT_ALLOWED_KEYS = Set.of(
            "seq",
            "taskId",
            "taskTitle",
            "projectTitle",
            "stdWorkHourAssign",
            "negotiationBaselineHours",
            "projectLastCompletedWorkHours",
            "projectSettlementWorkHours",
            "projectCreatedAt",
            "taskAssignedAt",
            "assignee",
            "reworkCount",
            "hours",
            "initialWorkHours",
            "remark",
            "workDate",
            "isRework",
            "logId");

    /** 员工「我的工时」简版导出：仅可选这些列（无全站默认联动） */
    private static final List<String> DEFAULT_EMPLOYEE_EXPORT_KEYS_ORDERED = List.of(
            "seq",
            "taskId",
            "taskTitle",
            "projectTitle",
            "stdWorkHourAssign",
            "negotiationBaselineHours",
            "projectSettlementWorkHours",
            "workDate",
            "initialWorkHours",
            "reworkCount",
            "remark");

    private static final Set<String> EMPLOYEE_EXPORT_ALLOWED_KEYS = Set.copyOf(DEFAULT_EMPLOYEE_EXPORT_KEYS_ORDERED);

    private static final Map<String, String> KNOWN_DEFAULTS;

    static {
        Map<String, String> m = new LinkedHashMap<>();
        m.put(KEY_TASK_DEFAULT_SUBMIT_DEADLINE_TIME, "18:00:00");
        m.put(KEY_TASK_STATUS_UI, DEFAULT_TASK_STATUS_UI_JSON);
        m.put(KEY_PROJECT_ASSIGNMENT_UI, DEFAULT_PROJECT_ASSIGNMENT_UI_JSON);
        m.put(KEY_WORK_HOUR_SIMPLE_EXPORT_COLUMNS, DEFAULT_WORK_HOUR_SIMPLE_EXPORT_COLUMNS_JSON);
        m.put(KEY_WORK_HOUR_EXPORT_SUMMARY, "true");
        m.put(KEY_WORK_HOUR_EXPORT_SUMMARY_FULL, "true");
        m.put(KEY_FORUM_COMMENT_PLACEHOLDERS, DEFAULT_FORUM_COMMENT_PLACEHOLDERS_JSON);
        KNOWN_DEFAULTS = Collections.unmodifiableMap(m);
    }

    private static final Set<String> PATCHABLE_KEYS = KNOWN_DEFAULTS.keySet();

    private static final DateTimeFormatter TIME_HH_MM_SS = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter TIME_HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private final SysSettingMapper sysSettingMapper;
    private final UserMapper userMapper;
    private final ObjectMapper objectMapper;

    public void ensureDefaultsExist() {
        for (Map.Entry<String, String> e : KNOWN_DEFAULTS.entrySet()) {
            if (sysSettingMapper.selectById(e.getKey()) == null) {
                String val = e.getValue();
                if (KEY_WORK_HOUR_EXPORT_SUMMARY_FULL.equals(e.getKey())) {
                    val = getValueOrDefault(KEY_WORK_HOUR_EXPORT_SUMMARY, val);
                }
                SysSetting s = new SysSetting();
                s.setSettingKey(e.getKey());
                s.setSettingValue(val);
                sysSettingMapper.insert(s);
            }
        }
    }

    public Map<String, String> listAll() {
        ensureDefaultsExist();
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : KNOWN_DEFAULTS.entrySet()) {
            out.put(e.getKey(), getValueOrDefault(e.getKey(), e.getValue()));
        }
        return out;
    }

    @Transactional
    public Map<String, String> patch(Map<String, String> body) {
        if (body == null) {
            return listAll();
        }
        for (Map.Entry<String, String> e : body.entrySet()) {
            String key = e.getKey();
            if (key == null || !PATCHABLE_KEYS.contains(key)) {
                continue;
            }
            String val = e.getValue() == null ? "" : e.getValue().trim();
            if (KEY_TASK_DEFAULT_SUBMIT_DEADLINE_TIME.equals(key)) {
                val = normalizeAndValidateTime(val);
            } else if (KEY_TASK_STATUS_UI.equals(key)) {
                val = normalizeTaskStatusUiJson(val);
            } else if (KEY_PROJECT_ASSIGNMENT_UI.equals(key)) {
                val = normalizeProjectAssignmentUiJson(val);
            } else if (KEY_WORK_HOUR_SIMPLE_EXPORT_COLUMNS.equals(key)) {
                val = normalizeWorkHourSimpleExportColumnsJson(val);
            } else if (KEY_WORK_HOUR_EXPORT_SUMMARY.equals(key)
                    || KEY_WORK_HOUR_EXPORT_SUMMARY_FULL.equals(key)) {
                val = normalizeBooleanStringSetting(val, key);
            } else if (KEY_FORUM_COMMENT_PLACEHOLDERS.equals(key)) {
                val = normalizeForumCommentPlaceholdersJson(val);
            }
            SysSetting row = sysSettingMapper.selectById(key);
            if (row == null) {
                row = new SysSetting();
                row.setSettingKey(key);
                row.setSettingValue(val);
                sysSettingMapper.insert(row);
            } else {
                row.setSettingValue(val);
                sysSettingMapper.updateById(row);
            }
        }
        return listAll();
    }

    /**
     * 任务列表排序：按配置的顺序；不在列表中的状态排到末组（sortKey=999）。
     */
    public List<String> getTaskStatusOrderListForSort() {
        try {
            String raw = getValueOrDefault(KEY_TASK_STATUS_UI, DEFAULT_TASK_STATUS_UI_JSON);
            JsonNode root = objectMapper.readTree(raw);
            JsonNode arr = root.get("order");
            if (arr == null || !arr.isArray() || arr.isEmpty()) {
                return builtinStatusOrder();
            }
            List<String> out = new ArrayList<>();
            for (JsonNode n : arr) {
                if (n != null && n.isTextual()) {
                    String s = n.asText();
                    if (!s.isBlank()) {
                        out.add(s.trim());
                    }
                }
            }
            if (out.isEmpty()) {
                return builtinStatusOrder();
            }
            return out;
        } catch (Exception e) {
            return builtinStatusOrder();
        }
    }

    public Map<String, Object> getDisplaySettingsForClient() {
        ensureDefaultsExist();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("taskStatusUi", readJsonObjectMap(getValueOrDefault(KEY_TASK_STATUS_UI, DEFAULT_TASK_STATUS_UI_JSON), DEFAULT_TASK_STATUS_UI_JSON));
        m.put("projectAssignmentUi", readJsonObjectMap(getValueOrDefault(KEY_PROJECT_ASSIGNMENT_UI, DEFAULT_PROJECT_ASSIGNMENT_UI_JSON), DEFAULT_PROJECT_ASSIGNMENT_UI_JSON));
        return m;
    }

    /** 论坛评论输入框占位：从系统设置读取；非法则回退默认 JSON。 */
    public List<String> getForumCommentPlaceholders() {
        ensureDefaultsExist();
        String raw = getValueOrDefault(KEY_FORUM_COMMENT_PLACEHOLDERS, DEFAULT_FORUM_COMMENT_PLACEHOLDERS_JSON);
        try {
            JsonNode arr = objectMapper.readTree(raw);
            if (!arr.isArray() || arr.isEmpty()) {
                return readDefaultForumPlaceholders();
            }
            List<String> out = new ArrayList<>();
            for (JsonNode n : arr) {
                if (n != null && n.isTextual()) {
                    String s = n.asText().trim();
                    if (!s.isEmpty() && s.length() <= 240) {
                        out.add(s);
                    }
                }
                if (out.size() >= 50) {
                    break;
                }
            }
            return out.isEmpty() ? readDefaultForumPlaceholders() : Collections.unmodifiableList(out);
        } catch (Exception e) {
            return readDefaultForumPlaceholders();
        }
    }

    private List<String> readDefaultForumPlaceholders() {
        try {
            return objectMapper.readValue(DEFAULT_FORUM_COMMENT_PLACEHOLDERS_JSON, new TypeReference<>() {
            });
        } catch (Exception e) {
            return List.of("发条友善的评论吧～");
        }
    }

    private Map<String, Object> readJsonObjectMap(String raw, String fallbackJson) {
        try {
            return objectMapper.readValue(raw, new TypeReference<>() {
            });
        } catch (Exception e) {
            try {
                return objectMapper.readValue(fallbackJson, new TypeReference<>() {
                });
            } catch (Exception e2) {
                return Map.of();
            }
        }
    }

    private static List<String> builtinStatusOrder() {
        return Stream.of(
                TaskStatus.PENDING_ACCEPT,
                TaskStatus.REJECT_PENDING,
                TaskStatus.IN_PROGRESS,
                TaskStatus.PENDING_REVIEW,
                TaskStatus.SENT_BACK,
                TaskStatus.EXPIRED,
                TaskStatus.COMPLETED,
                TaskStatus.CANCELLED
        ).collect(Collectors.toList());
    }

    private String normalizeTaskStatusUiJson(String raw) {
        if (raw == null || raw.isBlank()) {
            raw = DEFAULT_TASK_STATUS_UI_JSON;
        }
        try {
            JsonNode root = objectMapper.readTree(raw);
            if (!root.isObject() || !root.path("order").isArray() || root.path("order").isEmpty()) {
                throw new BusinessException("task.statusUi：须包含非空 order 数组");
            }
            JsonNode colors = root.path("colors");
            if (!colors.isObject()) {
                ((ObjectNode) root).set("colors", objectMapper.createObjectNode());
            }
            return objectMapper.writeValueAsString(root);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException("task.statusUi：须为合法 JSON（含 order、colors）");
        }
    }

    /** 管理端「工时记录」<strong>简版</strong>导出是否附加汇总块。 */
    public boolean isWorkHourExportSummarySimpleEnabled() {
        String v = getValueOrDefault(KEY_WORK_HOUR_EXPORT_SUMMARY, "true");
        return "true".equalsIgnoreCase(v.trim());
    }

    /** 管理端「工时记录」<strong>完整版</strong>导出是否附加汇总块。 */
    public boolean isWorkHourExportSummaryFullEnabled() {
        String v = getValueOrDefault(KEY_WORK_HOUR_EXPORT_SUMMARY_FULL, "true");
        return "true".equalsIgnoreCase(v.trim());
    }

    /**
     * @param mode 请求参数 {@code simple} 或 {@code full}（见导出接口）
     */
    public boolean isAdminWorkHourExportSummaryEnabledForMode(String mode) {
        if (mode != null && "simple".equalsIgnoreCase(mode.trim())) {
            return isWorkHourExportSummarySimpleEnabled();
        }
        return isWorkHourExportSummaryFullEnabled();
    }

    public List<String> getWorkHourSimpleExportColumnKeys() {
        try {
            String raw = getValueOrDefault(KEY_WORK_HOUR_SIMPLE_EXPORT_COLUMNS, DEFAULT_WORK_HOUR_SIMPLE_EXPORT_COLUMNS_JSON);
            return filterWorkHourExportKeysFromJsonArray(raw);
        } catch (Exception e) {
            return parseWorkHourColumnKeysFromDefaultJson();
        }
    }

    /** 解析用户个人配置的导出列 JSON，无效或为空返回 null（不用全站默认兜底） */
    public List<String> parseUserWorkHourExportColumnsOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            JsonNode arr = objectMapper.readTree(raw);
            if (!arr.isArray()) {
                return null;
            }
            List<String> out = new ArrayList<>();
            for (JsonNode n : arr) {
                if (n != null && n.isTextual()) {
                    String s = n.asText().trim();
                    if (WORK_HOUR_EXPORT_ALLOWED_KEYS.contains(s)) {
                        out.add(s);
                    }
                }
            }
            return out.isEmpty() ? null : out;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 简版导出列：管理员 = 个人配置（若有）否则全站设置；员工 = 个人配置（若有）否则 {@link #getDefaultEmployeeExportKeys()}。
     */
    public List<String> resolveWorkHourSimpleExportKeysForUser(Long userId) {
        if (userId == null) {
            return getWorkHourSimpleExportColumnKeys();
        }
        User u = userMapper.selectById(userId);
        if (u == null) {
            return getWorkHourSimpleExportColumnKeys();
        }
        if (Roles.USER.equals(u.getRole())) {
            List<String> p = parseUserEmployeeExportColumnsOrNull(u.getWorkHourSimpleExportColumns());
            if (p != null && !p.isEmpty()) {
                return p;
            }
            return getDefaultEmployeeExportKeys();
        }
        List<String> personal = parseUserWorkHourExportColumnsOrNull(u.getWorkHourSimpleExportColumns());
        if (personal != null && !personal.isEmpty()) {
            return personal;
        }
        return getWorkHourSimpleExportColumnKeys();
    }

    public List<String> getDefaultEmployeeExportKeys() {
        return List.copyOf(DEFAULT_EMPLOYEE_EXPORT_KEYS_ORDERED);
    }

    /** 员工个人资料保存的简版导出列（仅员工键；hours 等旧键会映射） */
    public List<String> parseUserEmployeeExportColumnsOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            JsonNode arr = objectMapper.readTree(raw);
            if (!arr.isArray()) {
                return null;
            }
            LinkedHashSet<String> ordered = new LinkedHashSet<>();
            for (JsonNode n : arr) {
                if (n != null && n.isTextual()) {
                    String s = mapEmployeeLegacyExportKey(n.asText().trim());
                    if (EMPLOYEE_EXPORT_ALLOWED_KEYS.contains(s)) {
                        ordered.add(s);
                    }
                }
            }
            return ordered.isEmpty() ? null : new ArrayList<>(ordered);
        } catch (Exception e) {
            return null;
        }
    }

    private static String mapEmployeeLegacyExportKey(String s) {
        if ("hours".equals(s)) {
            return "initialWorkHours";
        }
        if ("projectLastCompletedWorkHours".equals(s)) {
            return "projectSettlementWorkHours";
        }
        return s;
    }

    /** 按账号角色序列化个人导出列（员工仅允许 EMPLOYEE_EXPORT_ALLOWED_KEYS） */
    public String serializeWorkHourExportColumnsForUser(Long userId, List<String> keys) {
        User u = userMapper.selectById(userId);
        if (u == null) {
            throw new BusinessException("用户不存在");
        }
        if (Roles.USER.equals(u.getRole())) {
            return serializeEmployeeWorkHourExportColumns(keys);
        }
        return serializeWorkHourExportColumns(keys);
    }

    private String serializeEmployeeWorkHourExportColumns(List<String> keys) {
        if (keys == null || keys.isEmpty()) {
            throw new BusinessException("至少选择一列");
        }
        LinkedHashSet<String> ordered = new LinkedHashSet<>();
        for (String k : keys) {
            if (k == null || k.isBlank()) {
                continue;
            }
            String s = mapEmployeeLegacyExportKey(k.trim());
            if (!EMPLOYEE_EXPORT_ALLOWED_KEYS.contains(s)) {
                throw new BusinessException("非法导出列: " + k);
            }
            ordered.add(s);
        }
        if (ordered.isEmpty()) {
            throw new BusinessException("至少选择一列");
        }
        try {
            return objectMapper.writeValueAsString(new ArrayList<>(ordered));
        } catch (Exception e) {
            throw new BusinessException("导出列配置序列化失败");
        }
    }

    /** 校验并序列化个人导出列配置 */
    public String serializeWorkHourExportColumns(List<String> keys) {
        if (keys == null || keys.isEmpty()) {
            throw new BusinessException("至少选择一列");
        }
        LinkedHashSet<String> ordered = new LinkedHashSet<>();
        for (String k : keys) {
            if (k == null || k.isBlank()) {
                continue;
            }
            String s = k.trim();
            if (!WORK_HOUR_EXPORT_ALLOWED_KEYS.contains(s)) {
                throw new BusinessException("非法导出列: " + s);
            }
            ordered.add(s);
        }
        if (ordered.isEmpty()) {
            throw new BusinessException("至少选择一列");
        }
        try {
            return objectMapper.writeValueAsString(new ArrayList<>(ordered));
        } catch (Exception e) {
            throw new BusinessException("导出列配置序列化失败");
        }
    }

    private List<String> filterWorkHourExportKeysFromJsonArray(String raw) throws Exception {
        JsonNode arr = objectMapper.readTree(raw);
        if (!arr.isArray() || arr.isEmpty()) {
            return parseWorkHourColumnKeysFromDefaultJson();
        }
        List<String> out = new ArrayList<>();
        for (JsonNode n : arr) {
            if (n != null && n.isTextual()) {
                String s = n.asText().trim();
                if (WORK_HOUR_EXPORT_ALLOWED_KEYS.contains(s)) {
                    out.add(s);
                }
            }
        }
        if (out.isEmpty()) {
            return parseWorkHourColumnKeysFromDefaultJson();
        }
        return out;
    }

    private List<String> parseWorkHourColumnKeysFromDefaultJson() {
        try {
            JsonNode arr = objectMapper.readTree(DEFAULT_WORK_HOUR_SIMPLE_EXPORT_COLUMNS_JSON);
            List<String> out = new ArrayList<>();
            for (JsonNode n : arr) {
                if (n != null && n.isTextual()) {
                    out.add(n.asText().trim());
                }
            }
            return out.isEmpty() ? List.of("seq", "taskId", "taskTitle", "hours") : out;
        } catch (Exception e) {
            return List.of("seq", "taskId", "taskTitle", "hours");
        }
    }

    private String normalizeWorkHourSimpleExportColumnsJson(String raw) {
        if (raw == null || raw.isBlank()) {
            raw = DEFAULT_WORK_HOUR_SIMPLE_EXPORT_COLUMNS_JSON;
        }
        try {
            JsonNode arr = objectMapper.readTree(raw);
            if (!arr.isArray() || arr.isEmpty()) {
                throw new BusinessException("workHour.simpleExportColumns：须为非空 JSON 数组");
            }
            LinkedHashSet<String> keys = new LinkedHashSet<>();
            for (JsonNode n : arr) {
                if (n != null && n.isTextual()) {
                    String s = n.asText().trim();
                    if (!WORK_HOUR_EXPORT_ALLOWED_KEYS.contains(s)) {
                        throw new BusinessException("非法导出列键: " + s);
                    }
                    keys.add(s);
                }
            }
            if (keys.isEmpty()) {
                throw new BusinessException("workHour.simpleExportColumns：至少选择一列");
            }
            return objectMapper.writeValueAsString(new ArrayList<>(keys));
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException("workHour.simpleExportColumns：须为合法 JSON 数组");
        }
    }

    private String normalizeProjectAssignmentUiJson(String raw) {
        if (raw == null || raw.isBlank()) {
            raw = DEFAULT_PROJECT_ASSIGNMENT_UI_JSON;
        }
        try {
            JsonNode root = objectMapper.readTree(raw);
            if (!root.isObject() || !root.path("colors").isObject()) {
                throw new BusinessException("project.assignmentUi：须为包含 colors 对象的 JSON");
            }
            return objectMapper.writeValueAsString(root);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException("project.assignmentUi：须为合法 JSON");
        }
    }

    public LocalDateTime resolveDefaultSubmitDeadlineForCreate() {
        LocalTime t = parseConfiguredDeadlineTime();
        return LocalDateTime.of(LocalDate.now(), t);
    }

    private String getValueOrDefault(String key, String def) {
        SysSetting row = sysSettingMapper.selectById(key);
        if (row == null || row.getSettingValue() == null || row.getSettingValue().isBlank()) {
            return def;
        }
        return row.getSettingValue().trim();
    }

    private LocalTime parseConfiguredDeadlineTime() {
        ensureDefaultsExist();
        String raw = getValueOrDefault(KEY_TASK_DEFAULT_SUBMIT_DEADLINE_TIME, "18:00:00");
        try {
            if (raw.length() == 5 && raw.charAt(2) == ':') {
                return LocalTime.parse(raw, TIME_HH_MM);
            }
            return LocalTime.parse(raw, TIME_HH_MM_SS);
        } catch (DateTimeParseException e) {
            return LocalTime.of(18, 0, 0);
        }
    }

    private String normalizeForumCommentPlaceholdersJson(String raw) {
        if (raw == null || raw.isBlank()) {
            raw = DEFAULT_FORUM_COMMENT_PLACEHOLDERS_JSON;
        }
        try {
            JsonNode arr = objectMapper.readTree(raw);
            if (!arr.isArray() || arr.isEmpty()) {
                throw new BusinessException("forum.commentPlaceholders：须为非空 JSON 字符串数组");
            }
            List<String> out = new ArrayList<>();
            for (JsonNode n : arr) {
                if (n != null && n.isTextual()) {
                    String s = n.asText().trim();
                    if (!s.isEmpty() && s.length() <= 240) {
                        out.add(s);
                    }
                }
                if (out.size() >= 50) {
                    break;
                }
            }
            if (out.isEmpty()) {
                throw new BusinessException("forum.commentPlaceholders：至少保留一条非空文案");
            }
            return objectMapper.writeValueAsString(out);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException("forum.commentPlaceholders：须为合法 JSON 字符串数组");
        }
    }

    private static String normalizeBooleanStringSetting(String raw, String keyLabel) {
        if (raw == null || raw.isBlank()) {
            return "true";
        }
        String s = raw.trim().toLowerCase();
        if ("true".equals(s) || "1".equals(s) || "yes".equals(s) || "on".equals(s)) {
            return "true";
        }
        if ("false".equals(s) || "0".equals(s) || "no".equals(s) || "off".equals(s)) {
            return "false";
        }
        throw new BusinessException(keyLabel + "：须为 true / false（或 1 / 0）");
    }

    private static String normalizeAndValidateTime(String val) {
        if (val.isBlank()) {
            throw new BusinessException("请填写有效时间（如 18:00）");
        }
        LocalTime t;
        try {
            if (val.length() == 5 && val.charAt(2) == ':') {
                t = LocalTime.parse(val, TIME_HH_MM);
            } else {
                t = LocalTime.parse(val, TIME_HH_MM_SS);
            }
        } catch (DateTimeParseException e) {
            throw new BusinessException("时间格式须为 HH:mm 或 HH:mm:ss");
        }
        return t.format(TIME_HH_MM_SS);
    }
}
