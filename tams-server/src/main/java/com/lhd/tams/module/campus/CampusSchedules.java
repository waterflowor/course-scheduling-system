package com.lhd.tams.module.campus;

import com.lhd.tams.common.exception.BusinessException;
import com.lhd.tams.module.campus.CampusIdentity.Role;
import com.lhd.tams.module.campus.CampusIdentity.User;
import lombok.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static com.lhd.tams.module.campus.TeachingTasks.*;

@Service
public class CampusSchedules {
    private static final String RECORDS = "select s.*, c.name course_name, h.name teacher_name, g.name classes_name, " +
            "g.college, r.name classroom_name, r.code classroom_code from t_course_scheduling s " +
            "join t_course c on c.id=s.course_id join t_teacher h on h.id=s.teacher_id " +
            "join t_classes g on g.id=s.classes_id join t_classroom r on r.id=s.classroom_id where ";
    private final JdbcTemplate jdbc;
    private final CampusAccess access;

    public CampusSchedules(JdbcTemplate jdbc, CampusAccess access) {
        this.jdbc = jdbc;
        this.access = access;
    }

    public void lock() {
        jdbc.queryForObject("select id from t_schedule_lock where id=1 for update", Integer.class);
    }

    public List<Map<String, Object>> batches() {
        return jdbc.queryForList("select b.*, t.name term_name from t_scheduling_batch b join t_term t on t.id=b.term_id order by b.id desc");
    }

    @Transactional
    public void createBatch(User user, CampusRequests.Batch request) {
        lock();
        require(jdbc, "select id from t_term where id=?", request.getTermId(), "学期不存在");
        Set<Long> tasks = new LinkedHashSet<>(request.getTaskIds());
        Set<Long> rooms = new TreeSet<>(request.getClassroomIds());
        for (Long id : tasks) {
            Map<String, Object> task = require(jdbc, "select * from t_teaching_task where id=?", id, "任务书不存在");
            if (number(task, "term_id") != request.getTermId() || !"APPROVED".equals(task.get("status"))) {
                throw new BusinessException("批次只能选用本学期已通过的任务书");
            }
        }
        for (Long room : rooms) {
            room(room);
        }
        String starts = request.getSlotStarts().stream().distinct().sorted().map(LocalTime::toString).collect(Collectors.joining(","));
        String roomIds = rooms.stream().map(String::valueOf).collect(Collectors.joining(","));
        long id = insert("insert into t_scheduling_batch(term_id,status,slot_starts,classroom_ids) values (?,'DRAFT',?,?)", request.getTermId(), starts, roomIds);
        jdbc.batchUpdate("insert into t_batch_task(batch_id,task_id) values (?,?)",
                tasks.stream().map(task -> new Object[]{id, task}).collect(Collectors.toList()));
        access.audit(user, "BATCH_CREATE", id);
    }

    public List<Map<String, Object>> batchTasks(long id) {
        return jdbc.queryForList("select t.id,c.name course_name,g.name classes_name,b.failure_reason, " +
                "(select count(*) from t_course_scheduling s where s.batch_id=b.batch_id and s.task_id=b.task_id and s.status<>'VOID') scheduled_count " +
                "from t_batch_task b join t_teaching_task t on t.id=b.task_id join t_course c on c.id=t.course_id " +
                "join t_classes g on g.id=t.classes_id where b.batch_id=? order by t.total_hours desc,t.id", id);
    }

    @Transactional
    public List<Map<String, Object>> generate(User user, long id) {
        lock();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(50);
        Map<String, Object> batch = draftBatch(id);
        Map<String, Object> term = term(number(batch, "term_id"));
        List<Map<String, Object>> tasks = jdbc.queryForList("select t.*,g.student_count,g.enable_state class_enabled, " +
                "c.enable_state course_enabled,h.enable_state teacher_enabled from t_batch_task b join t_teaching_task t on t.id=b.task_id " +
                "join t_classes g on g.id=t.classes_id join t_course c on c.id=t.course_id join t_teacher h on h.id=t.teacher_id " +
                "where b.batch_id=? order by t.total_hours desc,t.id", id);
        List<LocalTime> starts = Arrays.stream(batch.get("slot_starts").toString().split(",")).map(LocalTime::parse).collect(Collectors.toList());
        List<Room> rooms = Arrays.stream(batch.get("classroom_ids").toString().split(","))
                .map(Long::parseLong).map(this::room).sorted(Comparator.comparingInt(Room::getCapacity).thenComparingLong(Room::getId))
                .collect(Collectors.toList());
        Map<LocalDate, List<Placement>> calendar = calendar(term);
        Set<Long> placed = calendar.values().stream().flatMap(Collection::stream)
                .filter(p -> Objects.equals(p.getBatchId(), id) && p.getTaskId() != null).map(Placement::getTaskId).collect(Collectors.toSet());
        List<String> incomplete = tasks.stream().filter(t -> !"APPROVED".equals(t.get("status")) || number(t, "student_count") < 1
                || number(t, "class_enabled") != 1 || number(t, "course_enabled") != 1 || number(t, "teacher_enabled") != 1)
                .map(t -> "任务书 " + number(t, "id") + " 的审核状态、班级人数或关联资料无效").collect(Collectors.toList());
        if (!incomplete.isEmpty()) {
            throw new BusinessException(String.join("；", incomplete));
        }
        for (Map<String, Object> task : tasks) {
            long taskId = number(task, "id");
            if (placed.contains(taskId)) {
                continue;
            }
            if (expired(deadline)) {
                failTask(id, taskId, "本次排课已达时间上限，请续排");
                continue;
            }
            List<LocalDate> days = dates(term, (int) number(task, "first_week"), (int) number(task, "last_week"), task.get("weekdays").toString());
            placeTask(id, task, days, starts, rooms, calendar, deadline);
        }
        access.audit(user, "BATCH_GENERATE", id);
        return batchTasks(id);
    }

    private void placeTask(long batchId, Map<String, Object> task, List<LocalDate> days, List<LocalTime> starts,
                           List<Room> rooms, Map<LocalDate, List<Placement>> calendar, long deadline) {
        long taskId = number(task, "id");
        Set<String> reasons = new TreeSet<>();
        for (LocalTime start : starts) {
            LocalTime finish = start.plusMinutes(number(task, "duration"));
            if (!finish.isAfter(start)) {
                reasons.add("约束5：课时跨日");
                continue;
            }
            for (Room room : rooms) {
                if (expired(deadline)) {
                    failTask(batchId, taskId, "本次排课已达时间上限，请续排");
                    return;
                }
                if (room.getCapacity() < number(task, "student_count")) {
                    reasons.add("教室容量不足");
                    continue;
                }
                List<Placement> candidates = new ArrayList<>(days.size());
                for (LocalDate day : days) {
                    Placement candidate = new Placement(0, batchId, taskId, number(task, "course_id"), number(task, "teacher_id"),
                            number(task, "classes_id"), room.getId(), day, start, finish);
                    List<Conflict> conflicts = conflicts(candidate, calendar.getOrDefault(day, Collections.emptyList()));
                    if (!conflicts.isEmpty()) {
                        conflicts.forEach(conflict -> reasons.add("约束" + conflict.getConstraints()));
                        break;
                    }
                    candidates.add(candidate);
                }
                if (candidates.size() == days.size()) {
                    jdbc.batchUpdate("insert into t_course_scheduling(batch_id,task_id,course_id,teacher_id,classes_id,classroom_id,date,attend_time,finish_time,status) " +
                            "values (?,?,?,?,?,?,?,?,?,'DRAFT')", candidates.stream().map(this::placementValues).collect(Collectors.toList()));
                    candidates.forEach(p -> calendar.computeIfAbsent(p.getDate(), ignored -> new ArrayList<>()).add(p));
                    failTask(batchId, taskId, null);
                    return;
                }
            }
        }
        failTask(batchId, taskId, "无可用组合：" + String.join("、", reasons));
    }

    private void failTask(long batchId, long taskId, String reason) {
        jdbc.update("update t_batch_task set failure_reason=? where batch_id=? and task_id=?", reason, batchId, taskId);
    }

    @Transactional
    public void publish(User user, long id) {
        lock();
        Map<String, Object> batch = draftBatch(id);
        List<Placement> drafts = jdbc.queryForList("select * from t_course_scheduling where batch_id=? and status='DRAFT'", id)
                .stream().map(CampusSchedules::placement).collect(Collectors.toList());
        if (drafts.isEmpty()) {
            throw new BusinessException("批次中没有可发布的草案");
        }
        Map<LocalDate, List<Placement>> calendar = calendar(term(number(batch, "term_id")));
        for (Placement draft : drafts) {
            requireNoConflicts(draft, calendar.getOrDefault(draft.getDate(), Collections.emptyList()));
        }
        jdbc.update("update t_course_scheduling set status='PUBLISHED' where batch_id=? and status='DRAFT'", id);
        jdbc.update("update t_scheduling_batch set status='PUBLISHED',published_at=current_timestamp where id=?", id);
        access.audit(user, "BATCH_PUBLISH", id);
    }

    @Transactional
    public void adjust(User user, long id, CampusRequests.Placement request) {
        lock();
        Placement prior = placement(require(jdbc, "select * from t_course_scheduling where id=? and batch_id is not null and status='DRAFT'", id,
                "该排课不存在或已发布"));
        Placement target = move(prior, request.getDate(), request.getAttendTime(), request.getClassroomId());
        validate(target);
        jdbc.update("update t_course_scheduling set classroom_id=?,date=?,attend_time=?,finish_time=? where id=?",
                target.getClassroom(), target.getDate(), target.getStart(), target.getFinish(), id);
        access.audit(user, "DRAFT_ADJUST", id);
    }

    @Transactional
    public void placeDraft(User user, long batchId, long taskId, CampusRequests.ManualPlacement request) {
        lock();
        Map<String, Object> batch = draftBatch(batchId);
        Map<String, Object> task = jdbc.queryForList("select t.* from t_batch_task b join t_teaching_task t on t.id=b.task_id " +
                "where b.batch_id=? and b.task_id=? and t.status='APPROVED'", batchId, taskId).stream().findFirst()
                .orElseThrow(() -> new BusinessException("任务书不属于该批次或未通过审核"));
        if (jdbc.queryForObject("select count(*) from t_course_scheduling where batch_id=? and task_id=? and status='DRAFT'",
                Integer.class, batchId, taskId) > 0) {
            throw new BusinessException("该任务已有草案，请直接调整或撤销后重排");
        }
        LocalTime start = request.getAttendTime();
        LocalTime finish = start.plusMinutes(number(task, "duration"));
        List<LocalDate> days = dates(term(number(batch, "term_id")), (int) number(task, "first_week"),
                (int) number(task, "last_week"), task.get("weekdays").toString());
        List<Object[]> rows = new ArrayList<>(days.size());
        for (LocalDate day : days) {
            Placement candidate = new Placement(0, batchId, taskId, number(task, "course_id"), number(task, "teacher_id"),
                    number(task, "classes_id"), request.getClassroomId(), day, start, finish);
            validate(candidate);
            rows.add(placementValues(candidate));
        }
        jdbc.batchUpdate("insert into t_course_scheduling(batch_id,task_id,course_id,teacher_id,classes_id,classroom_id,date,attend_time,finish_time,status) " +
                "values (?,?,?,?,?,?,?,?,?,'DRAFT')", rows);
        failTask(batchId, taskId, null);
        access.audit(user, "DRAFT_MANUAL", taskId);
    }

    @Transactional
    public void clearDraft(User user, long batchId, long taskId) {
        lock();
        draftBatch(batchId);
        if (jdbc.update("delete from t_course_scheduling where batch_id=? and task_id=? and status='DRAFT'", batchId, taskId) == 0) {
            throw new BusinessException("该任务书没有可撤销的草案");
        }
        failTask(batchId, taskId, "已撤销，可重新排课");
        access.audit(user, "DRAFT_CANCEL", batchId);
    }

    public List<Map<String, Object>> records(User user, Long batchId, Long teacher, Long classes, Long course, Long room,
                                             LocalDate from, LocalDate to) {
        StringBuilder sql = new StringBuilder(RECORDS);
        List<Object> args = new ArrayList<>();
        sql.append(user.getRole() == Role.SCHEDULER && batchId != null ? "s.status<>'VOID'" : "s.status='PUBLISHED'");
        addFilter(sql, args, "s.batch_id", batchId);
        addFilter(sql, args, "s.teacher_id", teacher);
        addFilter(sql, args, "s.classes_id", classes);
        addFilter(sql, args, "s.course_id", course);
        addFilter(sql, args, "s.classroom_id", room);
        if (user.getRole() == Role.TEACHER) {
            if (user.getTeacherId() == null) {
                access.denied(user);
            }
            addFilter(sql, args, "s.teacher_id", user.getTeacherId());
        }
        if (user.getRole() == Role.SECRETARY) {
            if (user.getCollege() == null) {
                access.denied(user);
            }
            addFilter(sql, args, "g.college", user.getCollege());
        }
        if (from != null) {
            sql.append(" and s.date>=?");
            args.add(from);
        }
        if (to != null) {
            sql.append(" and s.date<=?");
            args.add(to);
        }
        return jdbc.queryForList(sql.append(" order by s.date,s.attend_time,s.id").toString(), args.toArray());
    }

    Placement move(Placement prior, LocalDate day, LocalTime start, long room) {
        return new Placement(prior.getId(), prior.getBatchId(), prior.getTaskId(), prior.getCourse(), prior.getTeacher(), prior.getClasses(),
                room, day, start, start.plusMinutes(Duration.between(prior.getStart(), prior.getFinish()).toMinutes()));
    }

    void validate(Placement p) {
        Map<String, Object> batch = require(jdbc, "select * from t_scheduling_batch where id=?", p.getBatchId(), "排课批次不存在");
        Map<String, Object> term = term(number(batch, "term_id"));
        if (p.getDate().isBefore(date(term.get("start_date"))) || p.getDate().isAfter(date(term.get("end_date")))) {
            throw new BusinessException("约束4：上课日期不在学期校历内");
        }
        long minutes = Duration.between(p.getStart(), p.getFinish()).toMinutes();
        if (minutes < 1 || minutes > 240) {
            throw new BusinessException("约束5：课时必须为 1—240 分钟且不得跨日");
        }
        Map<String, Object> classes = require(jdbc, "select student_count from t_classes where id=?", p.getClasses(), "班级不存在");
        if (room(p.getClassroom()).getCapacity() < number(classes, "student_count")) {
            throw new BusinessException("教室容量不足");
        }
        List<Placement> existing = jdbc.queryForList("select * from t_course_scheduling where date=? and status<>'VOID' order by attend_time,id", p.getDate())
                .stream().map(CampusSchedules::placement).collect(Collectors.toList());
        requireNoConflicts(p, existing);
    }

    private Map<LocalDate, List<Placement>> calendar(Map<String, Object> term) {
        return jdbc.queryForList("select * from t_course_scheduling where date between ? and ? and status<>'VOID' order by date,attend_time,id",
                term.get("start_date"), term.get("end_date")).stream().map(CampusSchedules::placement).collect(Collectors.groupingBy(Placement::getDate));
    }

    static List<Conflict> conflicts(Placement proposed, List<Placement> existing) {
        List<Conflict> result = new ArrayList<>();
        for (Placement row : existing) {
            if (proposed.getId() != 0 && proposed.getId() == row.getId()) {
                continue;
            }
            List<Integer> rules = new ArrayList<>(3);
            if (proposed.getClassroom() == row.getClassroom()) rules.add(1);
            if (proposed.getTeacher() == row.getTeacher()) rules.add(2);
            if (proposed.getClasses() == row.getClasses()) rules.add(3);
            if (row.getTeacher() == 0 || row.getClasses() == 0 || row.getStart() == null || row.getFinish() == null) {
                throw new BusinessException("已有课表数据不完整，请核对记录 " + row.getId());
            }
            if (!rules.isEmpty() && proposed.getStart().isBefore(row.getFinish()) && row.getStart().isBefore(proposed.getFinish())) {
                result.add(new Conflict(row.getId(), row.getCourse(), row.getTeacher(), row.getClasses(), row.getDate(), row.getStart(), row.getFinish(), rules));
            }
        }
        return result;
    }

    private void requireNoConflicts(Placement proposed, List<Placement> existing) {
        List<Conflict> conflicts = conflicts(proposed, existing);
        if (!conflicts.isEmpty()) {
            throw new BusinessException(100002, conflicts, "上课时间冲突，请检查教室、教师和班级", null);
        }
    }

    private Map<String, Object> draftBatch(long id) {
        return require(jdbc, "select * from t_scheduling_batch where id=? and status='DRAFT'", id, "排课批次不存在或已发布");
    }

    private Map<String, Object> term(long id) {
        return require(jdbc, "select * from t_term where id=?", id, "学期不存在");
    }

    private Room room(long id) {
        Map<String, Object> row = require(jdbc, "select capacity from t_classroom where id=? and enable_state=1", id, "教室 " + id + " 不存在或已停用");
        return new Room(id, (int) number(row, "capacity"));
    }

    private static boolean expired(long deadline) {
        return System.nanoTime() - deadline >= 0;
    }

    private static void addFilter(StringBuilder sql, List<Object> args, String column, Object value) {
        if (value != null) {
            sql.append(" and ").append(column).append("=?");
            args.add(value);
        }
    }

    long insert(String sql, Object... values) {
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int index = 0; index < values.length; index++) {
                statement.setObject(index + 1, values[index]);
            }
            return statement;
        }, key);
        return Objects.requireNonNull(key.getKey()).longValue();
    }

    Object[] placementValues(Placement p) {
        return new Object[]{p.getBatchId(), p.getTaskId(), p.getCourse(), p.getTeacher(), p.getClasses(), p.getClassroom(),
                p.getDate(), p.getStart(), p.getFinish()};
    }

    static long number(Map<String, Object> row, String column) {
        Number n = (Number) row.get(column);
        return n == null ? 0 : n.longValue();
    }

    private static Long nullableId(Map<String, Object> row, String column) {
        return row.get(column) == null ? null : number(row, column);
    }

    private static LocalTime time(Object value) {
        return value == null ? null : LocalTime.parse(value.toString());
    }

    static Placement placement(Map<String, Object> row) {
        return new Placement(number(row, "id"), nullableId(row, "batch_id"), nullableId(row, "task_id"),
                number(row, "course_id"), number(row, "teacher_id"), number(row, "classes_id"), number(row, "classroom_id"),
                date(row.get("date")), time(row.get("attend_time")), time(row.get("finish_time")));
    }

    @Value
    static class Placement {
        long id;
        Long batchId;
        Long taskId;
        long course;
        long teacher;
        long classes;
        long classroom;
        LocalDate date;
        LocalTime start;
        LocalTime finish;
    }

    @Value
    static class Conflict {
        long recordId;
        long courseId;
        long teacherId;
        long classesId;
        LocalDate date;
        LocalTime attendTime;
        LocalTime finishTime;
        List<Integer> constraints;
    }

    @Value
    private static class Room {
        long id;
        int capacity;
    }
}
