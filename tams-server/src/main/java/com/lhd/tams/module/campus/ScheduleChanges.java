package com.lhd.tams.module.campus;

import com.lhd.tams.common.exception.BusinessException;
import com.lhd.tams.module.campus.CampusIdentity.Role;
import com.lhd.tams.module.campus.CampusIdentity.User;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static com.lhd.tams.module.campus.TeachingTasks.*;
import static com.lhd.tams.module.campus.CampusSchedules.*;

@Service
public class ScheduleChanges {
    private final JdbcTemplate jdbc;
    private final CampusSchedules schedules;
    private final CampusAccess access;

    public ScheduleChanges(JdbcTemplate jdbc, CampusSchedules schedules, CampusAccess access) {
        this.jdbc = jdbc;
        this.schedules = schedules;
        this.access = access;
    }

    public List<Map<String, Object>> list(User user) {
        String sql = "select a.*, c.name course_name, g.name classes_name, r.name new_classroom_name, " +
                "s.date original_date,s.attend_time original_attend_time from t_schedule_change a " +
                "join t_course_scheduling s on s.id=a.record_id join t_course c on c.id=s.course_id " +
                "join t_classes g on g.id=s.classes_id join t_classroom r on r.id=a.new_classroom_id where ";
        if (user.getRole() == Role.TEACHER) {
            return jdbc.queryForList(sql + "s.teacher_id=? order by a.id desc", user.getTeacherId());
        }
        if (user.getRole() == Role.SECRETARY) {
            return jdbc.queryForList(sql + "g.college=? and a.status<>'PENDING' order by a.id desc", user.getCollege());
        }
        return jdbc.queryForList(sql + "1=1 order by a.id desc");
    }

    @Transactional
    public void submit(User user, CampusRequests.Change request) {
        schedules.lock();
        Placement prior = published(request.getRecordId());
        if (!Long.valueOf(prior.getTeacher()).equals(user.getTeacherId())) {
            access.denied(user);
        }
        if (jdbc.queryForObject("select count(*) from t_schedule_change where record_id=? and status='PENDING'", Integer.class, prior.getId()) > 0) {
            throw new BusinessException("该课程已有待审批的调课申请");
        }
        Placement target = schedules.move(prior, request.getNewDate(), request.getNewAttendTime(), request.getNewClassroomId());
        if (target.getDate().equals(prior.getDate()) && target.getStart().equals(prior.getStart()) && target.getClassroom() == prior.getClassroom()) {
            throw new BusinessException("请修改上课日期、时间或教室");
        }
        schedules.validate(target);
        long id = schedules.insert("insert into t_schedule_change(record_id,new_date,new_attend_time,new_classroom_id,reason,status) values (?,?,?,?,?,'PENDING')",
                prior.getId(), request.getNewDate(), request.getNewAttendTime(), request.getNewClassroomId(), request.getReason().trim());
        access.audit(user, "CHANGE_SUBMIT", id);
    }

    @Transactional
    public void review(User user, long id, CampusRequests.Review review) {
        schedules.lock();
        Map<String, Object> change = require(jdbc, "select * from t_schedule_change where id=? and status='PENDING'", id, "申请不存在或已处理");
        String note = reviewNote(review);
        Long replacement = null;
        if (review.getApproved()) {
            Placement old = published(number(change, "record_id"));
            Placement target = schedules.move(old, date(change.get("new_date")),
                    java.time.LocalTime.parse(change.get("new_attend_time").toString()), number(change, "new_classroom_id"));
            schedules.validate(target);
            replacement = schedules.insert("insert into t_course_scheduling(batch_id,task_id,course_id,teacher_id,classes_id,classroom_id,date,attend_time,finish_time,status) " +
                    "values (?,?,?,?,?,?,?,?,?,'PUBLISHED')", schedules.placementValues(target));
            jdbc.update("update t_course_scheduling set status='VOID' where id=?", old.getId());
        }
        jdbc.update("update t_schedule_change set status=?,review_note=?,replacement_id=? where id=?",
                review.getApproved() ? "APPROVED" : "REJECTED", note, replacement, id);
        access.audit(user, "CHANGE_REVIEW", id);
    }

    private Placement published(long id) {
        return placement(require(jdbc, "select * from t_course_scheduling where id=? and status='PUBLISHED' and batch_id is not null", id,
                "只能对有效的已发布课表记录申请调课"));
    }
}
