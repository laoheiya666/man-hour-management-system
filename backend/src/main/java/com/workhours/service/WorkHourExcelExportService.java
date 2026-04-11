package com.workhours.service;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.write.style.column.LongestMatchColumnWidthStyleStrategy;
import com.alibaba.excel.write.style.row.SimpleRowHeightStyleStrategy;
import com.alibaba.excel.write.style.HorizontalCellStyleStrategy;
import com.alibaba.excel.write.metadata.style.WriteCellStyle;
import com.alibaba.excel.write.metadata.style.WriteFont;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class WorkHourExcelExportService {

    private static final int SUMMARY_ROW_COUNT = 4;

    /** Excel 列宽单位：约等于字符显示宽度系数（中文等宽字高约 2 个拉丁字符） */
    private static final int COLUMN_WIDTH_UNIT = 380;

    /** 单列最大宽度（POI 单位），约 60 个拉丁字符宽，避免过宽 */
    private static final int MAX_COLUMN_WIDTH_UNITS = 60 * 256;

    private static final DataFormatter DATA_FORMATTER = new DataFormatter();

    /**
     * 估算字符串在表格中的显示宽度（拉丁 1、CJK/全角约 2），用于列宽。
     */
    private static int displayWidthChars(String s) {
        if (s == null || s.isEmpty()) {
            return 0;
        }
        int w = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            // 常见 CJK、全角、部分符号按双倍宽估算
            if (ch >= 0x1100
                    || (ch >= 0x2E80 && ch <= 0x9FFF)
                    || (ch >= 0xA960 && ch <= 0xA97F)
                    || (ch >= 0xAC00 && ch <= 0xD7AF)
                    || (ch >= 0xF900 && ch <= 0xFAFF)
                    || (ch >= 0xFE10 && ch <= 0xFE19)
                    || (ch >= 0xFE30 && ch <= 0xFE6F)
                    || (ch >= 0xFF00 && ch <= 0xFF60)
                    || (ch >= 0xFFE0 && ch <= 0xFFE6)) {
                w += 2;
            } else {
                w += 1;
            }
        }
        return w;
    }

    private static String cellString(Cell cell) {
        if (cell == null) {
            return "";
        }
        if (cell.getCellType() == CellType.STRING) {
            return cell.getStringCellValue();
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            return DATA_FORMATTER.formatCellValue(cell);
        }
        if (cell.getCellType() == CellType.BOOLEAN) {
            return cell.getBooleanCellValue() ? "TRUE" : "FALSE";
        }
        if (cell.getCellType() == CellType.FORMULA) {
            try {
                return DATA_FORMATTER.formatCellValue(cell);
            } catch (Exception e) {
                return cell.toString();
            }
        }
        return "";
    }

    /**
     * 完整导出列顺序：项目结算工时仅保留 projectSettlementWorkHours（与 projectLastCompletedWorkHours 同义合并）；
     * 本段入账仅保留 initialWorkHours（与 hours 同义合并），避免 Excel 出现两列重复数据。
     */
    private static final List<String> FULL_ORDER = List.of(
            "seq",
            "taskId",
            "taskTitle",
            "projectTitle",
            "stdWorkHourAssign",
            "negotiationBaselineHours",
            "projectSettlementWorkHours",
            "projectCreatedAt",
            "taskAssignedAt",
            "assignee",
            "reworkCount",
            "initialWorkHours",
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
        LABELS.put("stdWorkHourAssign", "初次工时（分配时）");
        LABELS.put("negotiationBaselineHours", "当前约定工时（协商后）");
        LABELS.put("projectSettlementWorkHours", "项目最后完成工时（实际结算）");
        LABELS.put("projectLastCompletedWorkHours", "项目最后完成工时（实际结算）");
        LABELS.put("projectCreatedAt", "项目创建时间");
        LABELS.put("taskAssignedAt", "任务下发时间");
        LABELS.put("assignee", "负责人");
        LABELS.put("reworkCount", "返工次数");
        LABELS.put("initialWorkHours", "本段入账工时");
        LABELS.put("hours", "本段入账工时");
        LABELS.put("remark", "备注");
        LABELS.put("workDate", "记录时间");
        LABELS.put("isRework", "返工段工时");
        LABELS.put("logId", "记录ID");
    }

    public void write(
            OutputStream os,
            String mode,
            List<String> simpleColumnKeys,
            List<Map<String, Object>> rows,
            boolean summaryEnabled)
            throws IOException {
        List<String> keys;
        if ("simple".equalsIgnoreCase(mode)) {
            keys =
                    simpleColumnKeys != null && !simpleColumnKeys.isEmpty()
                            ? new ArrayList<>(simpleColumnKeys)
                            : new ArrayList<>(FULL_ORDER);
        } else {
            keys = new ArrayList<>(FULL_ORDER);
        }
        keys = normalizeExportKeys(keys);
        if (keys.isEmpty()) {
            keys = normalizeExportKeys(new ArrayList<>(FULL_ORDER));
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
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        EasyExcel.write(baos)
                .head(head)
                .registerWriteHandler(styleStrategy)
                .registerWriteHandler(new SimpleRowHeightStyleStrategy((short) 34, (short) 24))
                .registerWriteHandler(new LongestMatchColumnWidthStyleStrategy())
                .sheet("工时记录")
                .doWrite(data);

        byte[] excelBytes = baos.toByteArray();
        if (summaryEnabled) {
            excelBytes = prependSummaryBlock(excelBytes, rows, keys);
        }
        int detailHeaderRow = summaryEnabled ? SUMMARY_ROW_COUNT : 0;
        excelBytes = finalizeSheetLayout(excelBytes, detailHeaderRow);
        os.write(excelBytes);
    }

    /**
     * 简版配置中若同时存在 settlement/lastCompleted 或 hours/initialWorkHours，合并为单列（与单元格取值逻辑一致）。
     */
    private static List<String> normalizeExportKeys(List<String> keys) {
        if (keys == null || keys.isEmpty()) {
            return new ArrayList<>();
        }
        List<String> out = new ArrayList<>();
        boolean haveSettlement = false;
        boolean haveSegment = false;
        for (String raw : keys) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String k = raw.trim();
            switch (k) {
                case "projectLastCompletedWorkHours" -> {
                    if (!haveSettlement) {
                        out.add("projectSettlementWorkHours");
                        haveSettlement = true;
                    }
                }
                case "projectSettlementWorkHours" -> {
                    if (!haveSettlement) {
                        out.add(k);
                        haveSettlement = true;
                    }
                }
                case "hours" -> {
                    if (!haveSegment) {
                        out.add("initialWorkHours");
                        haveSegment = true;
                    }
                }
                case "initialWorkHours" -> {
                    if (!haveSegment) {
                        out.add(k);
                        haveSegment = true;
                    }
                }
                default -> out.add(k);
            }
        }
        return out;
    }

    /**
     * 统一调整列宽（中文显示宽度）、表头换行与数据行高度，避免遮挡；适用于有/无汇总块两种导出。
     */
    private static byte[] finalizeSheetLayout(byte[] rawExcel, int detailHeaderRowIndex) throws IOException {
        try (ByteArrayInputStream in = new ByteArrayInputStream(rawExcel);
                XSSFWorkbook wb = new XSSFWorkbook(in);
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.getSheetAt(0);
            polishSheetColumns(wb, sheet, detailHeaderRowIndex);
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static void polishSheetColumns(XSSFWorkbook wb, Sheet sheet, int detailHeaderRowIndex) {
        int lastRow = sheet.getLastRowNum();
        if (lastRow < detailHeaderRowIndex) {
            return;
        }
        int lastCol = 0;
        for (int r = detailHeaderRowIndex; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row != null && row.getLastCellNum() > 0) {
                lastCol = Math.max(lastCol, row.getLastCellNum() - 1);
            }
        }
        if (lastCol < 0) {
            return;
        }
        for (int c = 0; c <= lastCol; c++) {
            int maxDisp = 1;
            for (int r = detailHeaderRowIndex; r <= lastRow; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                String s = cellString(row.getCell(c));
                maxDisp = Math.max(maxDisp, displayWidthChars(s));
            }
            try {
                sheet.autoSizeColumn(c);
            } catch (Exception ignored) {
                sheet.setColumnWidth(c, 4800);
            }
            int autoW = sheet.getColumnWidth(c);
            int byText = (maxDisp + 4) * COLUMN_WIDTH_UNIT;
            int widthUnits = Math.min(MAX_COLUMN_WIDTH_UNITS, Math.max(12 * 256, Math.max(autoW * 135 / 100, byText)));
            sheet.setColumnWidth(c, widthUnits);
        }
        Row headerRow = sheet.getRow(detailHeaderRowIndex);
        if (headerRow != null) {
            headerRow.setHeightInPoints(Math.max(headerRow.getHeightInPoints(), 40f));
            for (int c = 0; c <= lastCol; c++) {
                Cell cell = headerRow.getCell(c);
                if (cell == null) {
                    continue;
                }
                CellStyle st = wb.createCellStyle();
                st.cloneStyleFrom(cell.getCellStyle());
                st.setWrapText(true);
                st.setVerticalAlignment(VerticalAlignment.CENTER);
                st.setAlignment(HorizontalAlignment.CENTER);
                cell.setCellStyle(st);
            }
        }
        for (int r = detailHeaderRowIndex + 1; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            float minH = 24f;
            for (int c = 0; c <= lastCol; c++) {
                Cell cell = row.getCell(c);
                if (cell == null) {
                    continue;
                }
                String s = cellString(cell);
                CellStyle st = wb.createCellStyle();
                st.cloneStyleFrom(cell.getCellStyle());
                st.setWrapText(true);
                st.setVerticalAlignment(VerticalAlignment.TOP);
                cell.setCellStyle(st);
                if (displayWidthChars(s) >= 24) {
                    minH = 40f;
                }
            }
            row.setHeightInPoints(Math.max(row.getHeightInPoints(), minH));
        }
    }

    private static byte[] prependSummaryBlock(byte[] rawExcel, List<Map<String, Object>> rows, List<String> columnKeys)
            throws IOException {
        try (ByteArrayInputStream in = new ByteArrayInputStream(rawExcel);
                XSSFWorkbook wb = new XSSFWorkbook(in);
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.getSheetAt(0);
            int lastRowBefore = sheet.getLastRowNum();
            if (lastRowBefore < 0) {
                wb.write(out);
                return out.toByteArray();
            }
            Row headerRow = sheet.getRow(0);
            int mergeLastCol = Math.max(columnKeys.size() - 1, 0);
            if (headerRow != null && headerRow.getLastCellNum() > 0) {
                mergeLastCol = Math.max(mergeLastCol, headerRow.getLastCellNum() - 1);
            }
            mergeLastCol = Math.max(mergeLastCol, 7);

            sheet.shiftRows(0, lastRowBefore, SUMMARY_ROW_COUNT, true, false);

            SummaryTotals tot = computeTotals(rows);

            Font titleFont = wb.createFont();
            titleFont.setBold(true);
            titleFont.setFontHeightInPoints((short) 12);
            CellStyle titleStyle = wb.createCellStyle();
            titleStyle.setAlignment(HorizontalAlignment.CENTER);
            titleStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            titleStyle.setFont(titleFont);
            titleStyle.setFillForegroundColor(IndexedColors.LIGHT_GREEN.getIndex());
            titleStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            CellStyle noteStyle = wb.createCellStyle();
            noteStyle.setVerticalAlignment(VerticalAlignment.TOP);
            noteStyle.setWrapText(true);
            Font noteFont = wb.createFont();
            noteFont.setFontHeightInPoints((short) 10);
            noteStyle.setFont(noteFont);

            Row r0 = sheet.createRow(0);
            r0.setHeightInPoints(22);
            Cell c0 = r0.createCell(0);
            c0.setCellValue("工时记录导出 · 汇总统计");
            c0.setCellStyle(titleStyle);
            sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, mergeLastCol));

            CellStyle labelLeftStyle = wb.createCellStyle();
            labelLeftStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            labelLeftStyle.setAlignment(HorizontalAlignment.LEFT);

            Row r1 = sheet.createRow(1);
            r1.setHeightInPoints(24);
            Cell cLabel = r1.createCell(0);
            cLabel.setCellValue("导出条数");
            cLabel.setCellStyle(labelLeftStyle);
            Cell cCount = r1.createCell(1);
            cCount.setCellValue(rows.size());
            CellStyle numStyle = wb.createCellStyle();
            numStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            numStyle.setAlignment(HorizontalAlignment.LEFT);
            cCount.setCellStyle(numStyle);

            Row r2 = sheet.createRow(2);
            r2.setHeightInPoints(72);
            CellStyle blockStyle = wb.createCellStyle();
            blockStyle.setWrapText(true);
            blockStyle.setVerticalAlignment(VerticalAlignment.TOP);
            blockStyle.setAlignment(HorizontalAlignment.LEFT);
            String statsBlock =
                    "入账工时合计：" + formatBd(tot.sumSegmentHours) + " 小时\n"
                            + "初次工时（分配时）合计：" + formatBd(tot.sumStdAssign) + " 小时\n"
                            + "返工次数合计：" + tot.sumReworkRounds;
            Cell cStats = r2.createCell(0);
            cStats.setCellValue(statsBlock);
            cStats.setCellStyle(blockStyle);
            sheet.addMergedRegion(new CellRangeAddress(2, 2, 0, mergeLastCol));

            Row r3 = sheet.createRow(3);
            r3.setHeightInPoints(76);
            Cell c30 = r3.createCell(0);
            c30.setCellValue(
                    "说明：入账工时合计为各导出行的本段入账工时之和。初次工时/返工次数为按明细行逐行加总，同一任务若有多条记录可能重复计入该任务的分配快照或返工轮次，"
                            + "汇总仅供参考，请以明细为准。");
            c30.setCellStyle(noteStyle);
            sheet.addMergedRegion(new CellRangeAddress(3, 3, 0, mergeLastCol));

            wb.write(out);
            return out.toByteArray();
        }
    }

    private static String formatBd(BigDecimal b) {
        if (b == null) {
            return "0";
        }
        return b.stripTrailingZeros().toPlainString();
    }

    private static SummaryTotals computeTotals(List<Map<String, Object>> rows) {
        BigDecimal sumSegment = BigDecimal.ZERO;
        BigDecimal sumStd = BigDecimal.ZERO;
        long sumRework = 0;
        for (Map<String, Object> row : rows) {
            BigDecimal seg = toBd(resolveField(row, "initialWorkHours"));
            if (seg == null) {
                seg = toBd(resolveField(row, "hours"));
            }
            if (seg != null) {
                sumSegment = sumSegment.add(seg);
            }
            BigDecimal std = toBd(row.get("stdWorkHourAssign"));
            if (std != null) {
                sumStd = sumStd.add(std);
            }
            sumRework += reworkRoundFromRow(row);
        }
        return new SummaryTotals(sumSegment, sumStd, sumRework);
    }

    /** 与明细列「返工次数」一致：优先 reworkRound，兼容 reworkCount 键 */
    private static long reworkRoundFromRow(Map<String, Object> row) {
        Object v = firstNonNull(row.get("reworkRound"), row.get("reworkCount"));
        return toLongCount(v);
    }

    private static long toLongCount(Object v) {
        if (v == null) {
            return 0;
        }
        if (v instanceof Number n) {
            return n.longValue();
        }
        try {
            String s = String.valueOf(v).trim();
            if (s.isEmpty()) {
                return 0;
            }
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private record SummaryTotals(BigDecimal sumSegmentHours, BigDecimal sumStdAssign, long sumReworkRounds) {}

    private static BigDecimal toBd(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof BigDecimal b) {
            return b;
        }
        if (v instanceof Number n) {
            return BigDecimal.valueOf(n.doubleValue());
        }
        try {
            String s = String.valueOf(v).trim();
            if (s.isEmpty()) {
                return null;
            }
            return new BigDecimal(s);
        } catch (Exception e) {
            return null;
        }
    }

    private static HorizontalCellStyleStrategy buildStyle() {
        WriteCellStyle head = new WriteCellStyle();
        head.setHorizontalAlignment(HorizontalAlignment.CENTER);
        head.setVerticalAlignment(VerticalAlignment.CENTER);
        head.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        head.setFillPatternType(FillPatternType.SOLID_FOREGROUND);
        WriteFont hf = new WriteFont();
        hf.setBold(true);
        hf.setFontHeightInPoints((short) 12);
        head.setWriteFont(hf);
        head.setWrapped(true);

        WriteCellStyle content = new WriteCellStyle();
        content.setVerticalAlignment(VerticalAlignment.TOP);
        content.setHorizontalAlignment(HorizontalAlignment.LEFT);
        content.setWrapped(true);
        WriteFont cf = new WriteFont();
        cf.setFontHeightInPoints((short) 11);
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
            case "hours",
                    "initialWorkHours",
                    "stdWorkHourAssign",
                    "negotiationBaselineHours",
                    "projectSettlementWorkHours",
                    "projectLastCompletedWorkHours" -> {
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
            case "initialWorkHours" -> firstNonNull(row.get("initialWorkHours"), row.get("hours"));
            case "projectSettlementWorkHours" ->
                    firstNonNull(row.get("projectSettlementWorkHours"), row.get("projectLastCompletedWorkHours"));
            case "projectLastCompletedWorkHours" ->
                    firstNonNull(row.get("projectSettlementWorkHours"), row.get("projectLastCompletedWorkHours"));
            case "hours" -> firstNonNull(row.get("initialWorkHours"), row.get("hours"));
            default -> row.get(key);
        };
    }

    private static Object firstNonNull(Object a, Object b) {
        return a != null ? a : b;
    }
}
