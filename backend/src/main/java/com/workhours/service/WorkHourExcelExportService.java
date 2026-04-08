package com.workhours.service;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.write.style.column.LongestMatchColumnWidthStyleStrategy;
import com.alibaba.excel.write.style.HorizontalCellStyleStrategy;
import com.alibaba.excel.write.metadata.style.WriteCellStyle;
import com.alibaba.excel.write.metadata.style.WriteFont;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.springframework.stereotype.Service;

import java.io.OutputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class WorkHourExcelExportService {

    private static final List<String> FULL_ORDER = List.of(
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

    private static final Map<String, String> LABELS = new LinkedHashMap<>();

    static {
        LABELS.put("seq", "序号");
        LABELS.put("taskId", "任务ID");
        LABELS.put("taskTitle", "任务名称");
        LABELS.put("projectTitle", "项目名称");
        LABELS.put("projectCreatedAt", "项目创建时间");
        LABELS.put("taskAssignedAt", "任务下发时间");
        LABELS.put("assignee", "负责人");
        LABELS.put("reworkCount", "打回次数");
        LABELS.put("hours", "工时(小时)");
        LABELS.put("remark", "备注");
        LABELS.put("workDate", "记录时间");
        LABELS.put("isRework", "返工段工时");
        LABELS.put("logId", "记录ID");
    }

    public void write(OutputStream os, String mode, List<String> simpleColumnKeys, List<Map<String, Object>> rows) {
        List<String> keys = "simple".equalsIgnoreCase(mode) ? simpleColumnKeys : FULL_ORDER;
        if (keys == null || keys.isEmpty()) {
            keys = FULL_ORDER;
        }
        List<List<String>> head = new ArrayList<>();
        for (String k : keys) {
            head.add(List.of(LABELS.getOrDefault(k, k)));
        }
        List<List<Object>> data = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            Map<String, Object> row = rows.get(i);
            Map<String, Object> lineMap = new LinkedHashMap<>(row);
            lineMap.put("seq", i + 1);
            List<Object> line = new ArrayList<>();
            for (String k : keys) {
                line.add(formatCell(lineMap, k));
            }
            data.add(line);
        }

        HorizontalCellStyleStrategy styleStrategy = buildStyle();
        EasyExcel.write(os)
                .head(head)
                .registerWriteHandler(new LongestMatchColumnWidthStyleStrategy())
                .registerWriteHandler(styleStrategy)
                .sheet("工时记录")
                .doWrite(data);
    }

    private static HorizontalCellStyleStrategy buildStyle() {
        WriteCellStyle head = new WriteCellStyle();
        head.setHorizontalAlignment(HorizontalAlignment.CENTER);
        head.setVerticalAlignment(VerticalAlignment.CENTER);
        head.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        head.setFillPatternType(FillPatternType.SOLID_FOREGROUND);
        WriteFont hf = new WriteFont();
        hf.setBold(true);
        hf.setFontHeightInPoints((short) 11);
        head.setWriteFont(hf);

        WriteCellStyle content = new WriteCellStyle();
        content.setVerticalAlignment(VerticalAlignment.CENTER);
        content.setHorizontalAlignment(HorizontalAlignment.LEFT);
        WriteFont cf = new WriteFont();
        cf.setFontHeightInPoints((short) 10);
        content.setWriteFont(cf);
        return new HorizontalCellStyleStrategy(head, content);
    }

    private static Object formatCell(Map<String, Object> row, String key) {
        Object v = resolveField(row, key);
        if (v == null) {
            return "";
        }
        return switch (key) {
            case "projectCreatedAt", "taskAssignedAt", "workDate" -> String.valueOf(v).replace('T', ' ');
            case "isRework" -> Boolean.TRUE.equals(v) ? "是" : "否";
            case "hours" -> {
                if (v instanceof BigDecimal b) {
                    yield b.stripTrailingZeros().toPlainString();
                }
                yield String.valueOf(v);
            }
            case "reworkCount" -> String.valueOf(v);
            default -> v instanceof BigDecimal b ? b.stripTrailingZeros().toPlainString() : String.valueOf(v);
        };
    }

    private static Object resolveField(Map<String, Object> row, String key) {
        return switch (key) {
            case "assignee" -> row.get("assigneeLabel");
            case "reworkCount" -> row.get("reworkRound");
            case "logId" -> row.get("id");
            default -> row.get(key);
        };
    }
}
