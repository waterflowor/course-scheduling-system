package com.lhd.tams.module.campus;

import org.apache.poi.ss.usermodel.Workbook;

import java.io.InputStream;
import java.util.List;
import java.util.Map;

public interface CampusExcel {
    List<CampusRequests.Task> readTasks(InputStream input);

    Workbook writeTaskTemplate();

    Workbook writeTimetable(List<Map<String, Object>> records);
}
