package com.lhd.tams.module.campus;

import com.lhd.tams.common.exception.BusinessException;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

@Component
@Order(Integer.MAX_VALUE)
class DefaultCampusExcel implements CampusExcel {
    private static final String[] TASK_HEADERS = {"课程ID", "教师ID", "班级ID", "总学时", "单次分钟", "起始周", "结束周", "上课星期", "授课方式"};
    private static final String[] SCHEDULE_HEADERS = {"日期", "上课时间", "下课时间", "课程", "教师", "班级", "学院", "教室编号", "教室"};
    private static final String[] SCHEDULE_FIELDS = {"date", "attend_time", "finish_time", "course_name", "teacher_name", "classes_name", "college", "classroom_code", "classroom_name"};

    @Override
    public List<CampusRequests.Task> readTasks(InputStream input) {
        try (Workbook workbook = WorkbookFactory.create(input)) {
            Sheet sheet = workbook.getSheetAt(0);
            DataFormatter formatter = new DataFormatter(Locale.ROOT);
            if (!Arrays.equals(TASK_HEADERS, cells(sheet.getRow(0), formatter))) {
                throw new BusinessException("任务书表头与项目模板不一致");
            }
            if (sheet.getLastRowNum() > 2000) {
                throw new BusinessException("每次最多导入 2000 条教学任务");
            }
            List<CampusRequests.Task> tasks = new ArrayList<>();
            for (int index = 1; index <= sheet.getLastRowNum(); index++) {
                String[] columns = cells(sheet.getRow(index), formatter);
                if (Arrays.stream(columns).allMatch(String::isEmpty)) continue;
                try {
                    CampusRequests.Task task = new CampusRequests.Task();
                    task.setCourseId(Long.valueOf(columns[0]));
                    task.setTeacherId(Long.valueOf(columns[1]));
                    task.setClassesId(Long.valueOf(columns[2]));
                    task.setTotalHours(new BigDecimal(columns[3]));
                    task.setDuration(Integer.valueOf(columns[4]));
                    task.setFirstWeek(Integer.valueOf(columns[5]));
                    task.setLastWeek(Integer.valueOf(columns[6]));
                    task.setWeekdays(Arrays.stream(columns[7].replace('，', ',').split(",", -1))
                            .map(String::trim).map(Integer::valueOf).collect(Collectors.toList()));
                    task.setTeachingMode(columns[8]);
                    tasks.add(task);
                } catch (NumberFormatException ex) {
                    throw new BusinessException("第 " + (index + 1) + " 行数字格式错误，请参考模板");
                }
            }
            if (tasks.isEmpty()) throw new BusinessException("请填写至少一条教学任务");
            return tasks;
        } catch (IOException | IllegalArgumentException ex) {
            throw new BusinessException("无法读取 Excel，请使用项目提供的模板");
        }
    }

    private String[] cells(Row row, DataFormatter formatter) {
        String[] values = new String[TASK_HEADERS.length];
        for (int i = 0; i < values.length; i++) {
            values[i] = row == null ? "" : formatter.formatCellValue(row.getCell(i)).trim();
        }
        return values;
    }

    @Override
    public Workbook writeTaskTemplate() {
        Workbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet("教学任务书");
        header(workbook, sheet, TASK_HEADERS);
        CellStyle text = workbook.createCellStyle();
        text.setDataFormat(workbook.createDataFormat().getFormat("@"));
        for (int column : new int[]{0, 1, 2, 7}) sheet.setDefaultColumnStyle(column, text);
        return workbook;
    }

    @Override
    public Workbook writeTimetable(List<Map<String, Object>> records) {
        Workbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet("已发布课表");
        header(workbook, sheet, SCHEDULE_HEADERS);
        int index = 1;
        for (Map<String, Object> record : records) {
            Row row = sheet.createRow(index++);
            for (int i = 0; i < SCHEDULE_FIELDS.length; i++) {
                Object value = record.get(SCHEDULE_FIELDS[i]);
                row.createCell(i).setCellValue(value == null ? "" : value.toString());
            }
        }
        return workbook;
    }

    private void header(Workbook workbook, Sheet sheet, String[] headers) {
        Font font = workbook.createFont();
        font.setBold(true);
        CellStyle style = workbook.createCellStyle();
        style.setFont(font);
        Row row = sheet.createRow(0);
        for (int i = 0; i < headers.length; i++) {
            Cell cell = row.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(style);
            sheet.setColumnWidth(i, 20 * 256);
        }
        sheet.createFreezePane(0, 1);
    }
}
