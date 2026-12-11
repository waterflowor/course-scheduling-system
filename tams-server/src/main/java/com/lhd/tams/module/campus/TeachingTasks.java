package com.lhd.tams.module.campus;

import com.lhd.tams.common.exception.BusinessException;
import com.lhd.tams.module.campus.CampusIdentity.Role;
import com.lhd.tams.module.campus.CampusIdentity.User;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class TeachingTasks {
    private final JdbcTemplate jdbc;
    private final CampusAccess access;

    public TeachingTasks(JdbcTemplate jdbc, CampusAccess access) {
        this.jdbc = jdbc;
        this.access = access;
    }

    public List<Map<String, Object>> terms() {
        return jdbc.queryForList("select * from t_term order by start_date desc, id desc");
    }

    @Transactional
    public void saveTerm(User user, Long id, CampusRequests.Term term) {
        if (term.getEndDate().isBefore(term.getStartDate()) || ChronoUnit.DAYS.between(term.getStartDate(), term.getEndDate()) > 365) {
            throw new BusinessException("请输入有效的学期起止日期（最多 366 天）");
        }
        if (id == null) {
            jdbc.update("insert into t_term(code,name,start_date,end_date) values (?,?,?,?)",
                    term.getCode().trim(), term.getName().trim(), term.getStartDate(), term.getEndDate());
        } else if (jdbc.update("update t_term set code=?,name=?,start_date=?,end_date=? where id=? " +
                "and not exists (select 1 from t_teaching_task where term_id=?)", term.getCode().trim(),
                term.getName().trim(), term.getStartDate(), term.getEndDate(), id, id) != 1) {
            throw new BusinessException("学期不存在或已有教学任务书");
        }
        access.audit(user, "TERM_SAVE", id);
    }

    public void removeTerm(long id) {
        if (jdbc.update("delete from t_term where id=? and not exists (select 1 from t_teaching_task where term_id=?) " +
                "and not exists (select 1 from t_scheduling_batch where term_id=?)", id, id, id) != 1) {
            throw new BusinessException("学期不存在或已被引用");
        }
    }

    public List<Map<String, Object>> list(User user, long termId) {
        String sql = "select t.*, c.name course_name, h.name teacher_name, s.name classes_name, s.major, s.student_count " +
                "from t_teaching_task t join t_course c on c.id=t.course_id join t_teacher h on h.id=t.teacher_id " +
                "join t_classes s on s.id=t.classes_id where t.term_id=?";
        return user.getRole() == Role.SECRETARY
                ? jdbc.queryForList(sql + " and t.college=? order by t.id desc", termId, user.getCollege())
                : jdbc.queryForList(sql + " order by t.id desc", termId);
    }

    @Transactional
    public void save(User user, Long id, CampusRequests.Task task) {
        if (task.getTermId() == null) {
            throw new BusinessException("请选择学期");
        }
        Map<String, Object> term = require(jdbc, "select * from t_term where id=? for update", task.getTermId(), "学期不存在");
        Map<String, Object> classes = require(jdbc, "select * from t_classes where id=? and enable_state=1", task.getClassesId(), "班级不存在或已停用");
        String college = (String) classes.get("college");
        if (college.trim().isEmpty() || ((Number) classes.get("student_count")).intValue() < 1) {
            throw new BusinessException("请先完善班级所属学院和人数");
        }
        if (!college.equals(user.getCollege())) {
            access.denied(user);
        }
        require(jdbc, "select id from t_course where id=? and enable_state=1", task.getCourseId(), "课程不存在或已停用");
        require(jdbc, "select id from t_teacher where id=? and enable_state=1", task.getTeacherId(), "教师不存在或已停用");
        String weekdays = task.getWeekdays().stream().distinct().sorted().map(String::valueOf).collect(Collectors.joining(","));
        dates(term, task.getFirstWeek(), task.getLastWeek(), weekdays);
        if (id == null) {
            jdbc.update("insert into t_teaching_task(term_id,course_id,teacher_id,classes_id,college,total_hours,duration,first_week,last_week,weekdays,teaching_mode,status) " +
                    "values (?,?,?,?,?,?,?,?,?,?,?,'SUBMITTED')", task.getTermId(), task.getCourseId(), task.getTeacherId(),
                    task.getClassesId(), college, task.getTotalHours(), task.getDuration(), task.getFirstWeek(), task.getLastWeek(), weekdays, task.getTeachingMode().trim());
        } else if (jdbc.update("update t_teaching_task set course_id=?,teacher_id=?,classes_id=?,total_hours=?,duration=?,first_week=?,last_week=?," +
                "weekdays=?,teaching_mode=?,status='SUBMITTED',review_note=null where id=? and term_id=? and college=? and status='RETURNED'",
                task.getCourseId(), task.getTeacherId(), task.getClassesId(), task.getTotalHours(), task.getDuration(), task.getFirstWeek(),
                task.getLastWeek(), weekdays, task.getTeachingMode().trim(), id, task.getTermId(), college) != 1) {
            throw new BusinessException("只能修改并重提本学院该学期被退回的任务书");
        }
        access.audit(user, "TASK_SUBMIT", id);
    }

    @Transactional
    public int importTasks(User user, long termId, List<CampusRequests.Task> tasks, javax.validation.Validator validator) {
        for (int i = 0; i < tasks.size(); i++) {
            CampusRequests.Task task = tasks.get(i);
            task.setTermId(termId);
            String errors = validator.validate(task).stream().map(error -> error.getPropertyPath() + " " + error.getMessage())
                    .sorted().collect(Collectors.joining("、"));
            if (!errors.isEmpty()) throw new BusinessException("第 " + (i + 1) + " 条任务不合法：" + errors);
            save(user, null, task);
        }
        return tasks.size();
    }

    @Transactional
    public void review(User user, long id, CampusRequests.Review review) {
        if (jdbc.update("update t_teaching_task set status=?,review_note=? where id=? and status='SUBMITTED'",
                review.getApproved() ? "APPROVED" : "RETURNED", reviewNote(review), id) != 1) {
            throw new BusinessException("任务书不存在或已处理");
        }
        access.audit(user, "TASK_REVIEW", id);
    }

    static String reviewNote(CampusRequests.Review review) {
        String note = review.getNote() == null ? "" : review.getNote().trim();
        if (!review.getApproved() && note.isEmpty()) {
            throw new BusinessException("退回或驳回时必须填写意见");
        }
        return note;
    }

    static Map<String, Object> require(JdbcTemplate jdbc, String sql, long id, String message) {
        return jdbc.queryForList(sql, id).stream().findFirst().orElseThrow(() -> new BusinessException(message));
    }

    static LocalDate date(Object value) {
        return LocalDate.parse(value.toString());
    }

    static List<LocalDate> dates(Map<String, Object> term, int first, int last, String weekdays) {
        LocalDate start = date(term.get("start_date"));
        LocalDate end = date(term.get("end_date"));
        long weekCount = ChronoUnit.DAYS.between(start, end) / 7 + 1;
        if (first < 1 || last < first || last > weekCount) {
            throw new BusinessException("教学周范围超出学期校历");
        }
        Set<String> days = new HashSet<>(Arrays.asList(weekdays.split(",")));
        List<LocalDate> result = new ArrayList<>();
        LocalDate lastDay = start.plusWeeks(last).minusDays(1);
        for (LocalDate day = start.plusWeeks(first - 1L); !day.isAfter(end) && !day.isAfter(lastDay); day = day.plusDays(1)) {
            if (days.contains(String.valueOf(day.getDayOfWeek().getValue()))) {
                result.add(day);
            }
        }
        if (result.isEmpty()) {
            throw new BusinessException("教学周范围内没有匹配的上课日期");
        }
        return result;
    }
}
