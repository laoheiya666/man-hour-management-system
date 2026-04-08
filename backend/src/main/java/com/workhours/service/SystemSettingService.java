package com.workhours.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.workhours.common.BusinessException;
import com.workhours.constant.TaskStatus;
import com.workhours.entity.SysSetting;
import com.workhours.mapper.SysSettingMapper;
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
     * 任务状态展示：order 决定列表排序优先级（前项优先）；colors 为 #RRGGBB。
     */
    public static final String DEFAULT_TASK_STATUS_UI_JSON = "{\"order\":[\"PENDING_ACCEPT\",\"REJECT_PENDING\",\"IN_PROGRESS\",\"PENDING_REVIEW\",\"SENT_BACK\",\"EXPIRED\",\"COMPLETED\",\"CANCELLED\"],\"colors\":{\"PENDING_ACCEPT\":\"#f56c6c\",\"REJECT_PENDING\":\"#e6a23c\",\"IN_PROGRESS\":\"#409eff\",\"PENDING_REVIEW\":\"#67c23a\",\"SENT_BACK\":\"#e6a23c\",\"EXPIRED\":\"#a16207\",\"COMPLETED\":\"#67c23a\",\"CANCELLED\":\"#909399\"}}";

    public static final String DEFAULT_PROJECT_ASSIGNMENT_UI_JSON = "{\"colors\":{\"ASSIGNED\":\"#409eff\",\"UNASSIGNED\":\"#f56c6c\"}}";

    public static final String DEFAULT_WORK_HOUR_SIMPLE_EXPORT_COLUMNS_JSON =
            "[\"seq\",\"taskId\",\"taskTitle\",\"projectTitle\",\"projectCreatedAt\",\"taskAssignedAt\",\"assignee\",\"reworkCount\",\"hours\"]";

    private static final Set<String> WORK_HOUR_EXPORT_ALLOWED_KEYS = Set.of(
            "seq",
            "taskId",
            "taskTitle",
            "projectTitle",
            "projectCreatedAt",
            "taskAssignedAt",
            "assignee",
            "reworkCount",
            "hours",
            "remark",
            "workDate",
            "isRework",
            "logId");

    private static final Map<String, String> KNOWN_DEFAULTS;

    static {
        Map<String, String> m = new LinkedHashMap<>();
        m.put(KEY_TASK_DEFAULT_SUBMIT_DEADLINE_TIME, "18:00:00");
        m.put(KEY_TASK_STATUS_UI, DEFAULT_TASK_STATUS_UI_JSON);
        m.put(KEY_PROJECT_ASSIGNMENT_UI, DEFAULT_PROJECT_ASSIGNMENT_UI_JSON);
        m.put(KEY_WORK_HOUR_SIMPLE_EXPORT_COLUMNS, DEFAULT_WORK_HOUR_SIMPLE_EXPORT_COLUMNS_JSON);
        KNOWN_DEFAULTS = Collections.unmodifiableMap(m);
    }

    private static final Set<String> PATCHABLE_KEYS = KNOWN_DEFAULTS.keySet();

    private static final DateTimeFormatter TIME_HH_MM_SS = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter TIME_HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private final SysSettingMapper sysSettingMapper;
    private final ObjectMapper objectMapper;

    public void ensureDefaultsExist() {
        for (Map.Entry<String, String> e : KNOWN_DEFAULTS.entrySet()) {
            if (sysSettingMapper.selectById(e.getKey()) == null) {
                SysSetting s = new SysSetting();
                s.setSettingKey(e.getKey());
                s.setSettingValue(e.getValue());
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

    public List<String> getWorkHourSimpleExportColumnKeys() {
        try {
            String raw = getValueOrDefault(KEY_WORK_HOUR_SIMPLE_EXPORT_COLUMNS, DEFAULT_WORK_HOUR_SIMPLE_EXPORT_COLUMNS_JSON);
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
        } catch (Exception e) {
            return parseWorkHourColumnKeysFromDefaultJson();
        }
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
