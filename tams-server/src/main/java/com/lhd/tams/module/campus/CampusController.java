package com.lhd.tams.module.campus;

import com.lhd.tams.common.model.ApiResult;
import com.lhd.tams.module.campus.CampusIdentity.Role;
import com.lhd.tams.module.campus.CampusIdentity.User;
import org.springframework.http.ResponseEntity;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.multipart.MultipartFile;
import org.apache.poi.ss.usermodel.Workbook;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.validation.Validator;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("campus")
public class CampusController {
    private final CampusAccess access;
    private final TeachingTasks tasks;
    private final CampusSchedules schedules;
    private final ScheduleChanges changes;
    private final CampusExcel excel;
    private final Validator validator;

    public CampusController(CampusAccess access, TeachingTasks tasks, CampusSchedules schedules, ScheduleChanges changes,
                            ObjectProvider<CampusExcel> templates, Validator validator) {
        this.access = access;
        this.tasks = tasks;
        this.schedules = schedules;
        this.changes = changes;
        this.excel = templates.orderedStream().findFirst().orElseThrow(IllegalStateException::new);
        this.validator = validator;
    }

    @PostMapping("session/demo")
    public ResponseEntity<ApiResult<User>> demoLogin(HttpServletRequest request, @RequestParam Role role,
                                                     @RequestParam(required = false) String college,
                                                     @RequestParam(required = false) Long teacherId) {
        return ResponseEntity.ok(new ApiResult<>(access.demo(request, role, college, teacherId)));
    }

    @PostMapping("session/logout")
    public ResponseEntity<ApiResult<?>> logout(HttpServletRequest request) {
        if (request.getSession(false) != null) request.getSession(false).invalidate();
        return ResponseEntity.ok(new ApiResult<>(""));
    }

    @GetMapping("session/me")
    public ResponseEntity<ApiResult<User>> me(HttpServletRequest request) {
        return ResponseEntity.ok(new ApiResult<>((User) request.getAttribute(CampusAccess.USER)));
    }

    @GetMapping("terms")
    public ResponseEntity<ApiResult<List<Map<String, Object>>>> terms() {
        return ResponseEntity.ok(new ApiResult<>(tasks.terms()));
    }

    @GetMapping("audit")
    public ResponseEntity<ApiResult<List<Map<String, Object>>>> audit(HttpServletRequest request) {
        access.user(request, Role.ADMIN);
        return ResponseEntity.ok(new ApiResult<>(access.recentAudit()));
    }

    @PostMapping("terms")
    public ResponseEntity<ApiResult<?>> createTerm(HttpServletRequest request, @Validated @RequestBody CampusRequests.Term body) {
        tasks.saveTerm(access.user(request, Role.SCHEDULER), null, body);
        return ResponseEntity.ok(new ApiResult<>(""));
    }

    @PutMapping("terms/{id}")
    public ResponseEntity<ApiResult<?>> updateTerm(HttpServletRequest request, @PathVariable Long id,
                                                    @Validated @RequestBody CampusRequests.Term body) {
        tasks.saveTerm(access.user(request, Role.SCHEDULER), id, body);
        return ResponseEntity.ok(new ApiResult<>(""));
    }

    @DeleteMapping("terms/{id}")
    public ResponseEntity<ApiResult<?>> deleteTerm(HttpServletRequest request, @PathVariable Long id) {
        User user = access.user(request, Role.SCHEDULER);
        tasks.removeTerm(id);
        access.audit(user, "TERM_DELETE", id);
        return ResponseEntity.ok(new ApiResult<>(""));
    }

    @GetMapping("terms/{termId}/tasks")
    public ResponseEntity<ApiResult<List<Map<String, Object>>>> taskList(HttpServletRequest request, @PathVariable long termId) {
        return ResponseEntity.ok(new ApiResult<>(tasks.list(access.user(request, Role.SCHEDULER, Role.SECRETARY), termId)));
    }

    @GetMapping("tasks/template")
    public void taskTemplate(HttpServletRequest request, HttpServletResponse response) throws IOException {
        access.user(request, Role.SECRETARY);
        writeWorkbook(response, "teaching-tasks.xlsx", excel.writeTaskTemplate());
    }

    @PostMapping("terms/{termId}/tasks/import")
    public ResponseEntity<ApiResult<Integer>> importTasks(HttpServletRequest request, @PathVariable long termId,
                                                         @RequestParam MultipartFile file) throws IOException {
        User user = access.user(request, Role.SECRETARY);
        try (InputStream input = file.getInputStream()) {
            return ResponseEntity.ok(new ApiResult<>(tasks.importTasks(user, termId, excel.readTasks(input), validator)));
        }
    }

    @PostMapping("terms/{termId}/tasks")
    public ResponseEntity<ApiResult<?>> createTask(HttpServletRequest request, @PathVariable long termId,
                                                    @Validated @RequestBody CampusRequests.Task body) {
        body.setTermId(termId);
        tasks.save(access.user(request, Role.SECRETARY), null, body);
        return ResponseEntity.ok(new ApiResult<>(""));
    }

    @PutMapping("tasks/{id}")
    public ResponseEntity<ApiResult<?>> updateTask(HttpServletRequest request, @PathVariable long id,
                                                    @Validated @RequestBody CampusRequests.Task body) {
        tasks.save(access.user(request, Role.SECRETARY), id, body);
        return ResponseEntity.ok(new ApiResult<>(""));
    }

    @PutMapping("tasks/{id}/review")
    public ResponseEntity<ApiResult<?>> reviewTask(HttpServletRequest request, @PathVariable long id,
                                                    @Validated @RequestBody CampusRequests.Review body) {
        tasks.review(access.user(request, Role.SCHEDULER), id, body);
        return ResponseEntity.ok(new ApiResult<>(""));
    }

    @GetMapping("batches")
    public ResponseEntity<ApiResult<List<Map<String, Object>>>> batches(HttpServletRequest request) {
        access.user(request, Role.SCHEDULER);
        return ResponseEntity.ok(new ApiResult<>(schedules.batches()));
    }

    @PostMapping("batches")
    public ResponseEntity<ApiResult<?>> createBatch(HttpServletRequest request, @Validated @RequestBody CampusRequests.Batch body) {
        schedules.createBatch(access.user(request, Role.SCHEDULER), body);
        return ResponseEntity.ok(new ApiResult<>(""));
    }

    @GetMapping("batches/{id}/tasks")
    public ResponseEntity<ApiResult<List<Map<String, Object>>>> batchTasks(HttpServletRequest request, @PathVariable long id) {
        access.user(request, Role.SCHEDULER);
        return ResponseEntity.ok(new ApiResult<>(schedules.batchTasks(id)));
    }

    @PostMapping("batches/{id}/generate")
    public ResponseEntity<ApiResult<List<Map<String, Object>>>> generate(HttpServletRequest request, @PathVariable long id) {
        return ResponseEntity.ok(new ApiResult<>(schedules.generate(access.user(request, Role.SCHEDULER), id)));
    }

    @PutMapping("batches/{id}/publish")
    public ResponseEntity<ApiResult<?>> publish(HttpServletRequest request, @PathVariable long id) {
        schedules.publish(access.user(request, Role.SCHEDULER), id);
        return ResponseEntity.ok(new ApiResult<>(""));
    }

    @PutMapping("records/{id}/draft")
    public ResponseEntity<ApiResult<?>> adjustDraft(HttpServletRequest request, @PathVariable long id,
                                                     @Validated @RequestBody CampusRequests.Placement body) {
        schedules.adjust(access.user(request, Role.SCHEDULER), id, body);
        return ResponseEntity.ok(new ApiResult<>(""));
    }

    @PostMapping("batches/{batchId}/tasks/{taskId}/draft")
    public ResponseEntity<ApiResult<?>> placeDraft(HttpServletRequest request, @PathVariable long batchId,
                                                   @PathVariable long taskId, @Validated @RequestBody CampusRequests.ManualPlacement body) {
        schedules.placeDraft(access.user(request, Role.SCHEDULER), batchId, taskId, body);
        return ResponseEntity.ok(new ApiResult<>(""));
    }

    @DeleteMapping("batches/{batchId}/tasks/{taskId}/draft")
    public ResponseEntity<ApiResult<?>> clearDraft(HttpServletRequest request, @PathVariable long batchId, @PathVariable long taskId) {
        schedules.clearDraft(access.user(request, Role.SCHEDULER), batchId, taskId);
        return ResponseEntity.ok(new ApiResult<>(""));
    }

    @GetMapping("records")
    public ResponseEntity<ApiResult<List<Map<String, Object>>>> records(HttpServletRequest request,
                                                                         @RequestParam(required = false) Long batchId,
                                                                         @RequestParam(required = false) Long teacherId,
                                                                         @RequestParam(required = false) Long classesId,
                                                                         @RequestParam(required = false) Long courseId,
                                                                         @RequestParam(required = false) Long classroomId,
                                                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        User user = access.user(request, Role.SCHEDULER, Role.SECRETARY, Role.TEACHER);
        return ResponseEntity.ok(new ApiResult<>(schedules.records(user, batchId, teacherId, classesId, courseId, classroomId, from, to)));
    }

    @GetMapping("changes")
    public ResponseEntity<ApiResult<List<Map<String, Object>>>> changes(HttpServletRequest request) {
        return ResponseEntity.ok(new ApiResult<>(changes.list(access.user(request, Role.SCHEDULER, Role.SECRETARY, Role.TEACHER))));
    }

    @GetMapping("records/export")
    public void export(HttpServletRequest request, HttpServletResponse response,
                       @RequestParam(required = false) Long batchId, @RequestParam(required = false) Long classesId,
                       @RequestParam(required = false) Long teacherId, @RequestParam(required = false) Long courseId,
                       @RequestParam(required = false) Long classroomId,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) throws IOException {
        User user = access.user(request, Role.SCHEDULER, Role.SECRETARY, Role.TEACHER);
        List<Map<String, Object>> rows = schedules.records(user, batchId, teacherId, classesId, courseId, classroomId, from, to);
        rows.removeIf(row -> !"PUBLISHED".equals(row.get("status")));
        writeWorkbook(response, "timetable.xlsx", excel.writeTimetable(rows));
    }

    private void writeWorkbook(HttpServletResponse response, String filename, Workbook workbook) throws IOException {
        try (Workbook closeable = workbook) {
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setHeader("Content-Disposition", "attachment; filename=" + filename);
            closeable.write(response.getOutputStream());
        }
    }

    @PostMapping("changes")
    public ResponseEntity<ApiResult<?>> requestChange(HttpServletRequest request, @Validated @RequestBody CampusRequests.Change body) {
        changes.submit(access.user(request, Role.TEACHER), body);
        return ResponseEntity.ok(new ApiResult<>(""));
    }

    @PutMapping("changes/{id}/review")
    public ResponseEntity<ApiResult<?>> reviewChange(HttpServletRequest request, @PathVariable long id,
                                                     @Validated @RequestBody CampusRequests.Review body) {
        changes.review(access.user(request, Role.SCHEDULER), id, body);
        return ResponseEntity.ok(new ApiResult<>(""));
    }
}
