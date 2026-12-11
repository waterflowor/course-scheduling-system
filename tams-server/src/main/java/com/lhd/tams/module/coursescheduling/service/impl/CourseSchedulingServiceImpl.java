package com.lhd.tams.module.coursescheduling.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.lhd.tams.common.consts.ErrorCodeEnum;
import com.lhd.tams.common.exception.BusinessException;
import com.lhd.tams.module.campus.CampusSchedules;
import com.lhd.tams.module.coursescheduling.dao.CourseSchedulingMapper;
import com.lhd.tams.module.coursescheduling.model.convert.AbstractCourseSchedulingConverter;
import com.lhd.tams.module.coursescheduling.model.data.CourseSchedulingDO;
import com.lhd.tams.module.coursescheduling.model.dto.CourseSchedulingBatchSaveDTO;
import com.lhd.tams.module.coursescheduling.model.dto.CourseSchedulingQuery;
import com.lhd.tams.module.coursescheduling.model.dto.CourseSchedulingSaveDTO;
import com.lhd.tams.module.coursescheduling.model.dto.CourseSchedulingTimeUpdateDTO;
import com.lhd.tams.module.coursescheduling.model.vo.CourseSchedulingListVO;
import com.lhd.tams.module.coursescheduling.model.vo.CourseSchedulingReportVO;
import com.lhd.tams.module.coursescheduling.service.CourseSchedulingService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Slf4j
@Service
public class CourseSchedulingServiceImpl extends ServiceImpl<CourseSchedulingMapper, CourseSchedulingDO> implements CourseSchedulingService {

    private final CampusSchedules campusSchedules;

    public CourseSchedulingServiceImpl(CampusSchedules campusSchedules) {
        this.campusSchedules = campusSchedules;
    }

    @Override
    public List<CourseSchedulingListVO> listCourseScheduling(CourseSchedulingQuery query) {

        QueryWrapper<CourseSchedulingDO> queryWrapper = Wrappers.<CourseSchedulingDO>query()
                .in(query.getClassroomIdList() != null && query.getClassroomIdList().size() > 0, "cs.classroom_id", query.getClassroomIdList())
                .in(query.getCourseIdList() != null && query.getCourseIdList().size() > 0, "cs.course_id", query.getCourseIdList())
                .in(query.getTeacherIdList() != null && query.getTeacherIdList().size() > 0, "cs.teacher_id", query.getTeacherIdList())
                .in(query.getClassesIdList() != null && query.getClassesIdList().size() > 0, "cs.classes_id", query.getClassesIdList())
                .ge(StringUtils.isNotEmpty(query.getStartDate()), "cs.date", query.getStartDate())
                .le(StringUtils.isNotEmpty(query.getEndDate()), "cs.date", query.getEndDate())
                .eq(StringUtils.isNotEmpty(query.getAttendTime()), "cs.attend_time", query.getAttendTime())
                .eq(StringUtils.isNotEmpty(query.getFinishTime()), "cs.finish_time", query.getFinishTime());

        return baseMapper.selectCourseSchedulingList(queryWrapper);
    }

    @Override
    public CourseSchedulingListVO getCourseSchedulingById(Long id) {

        return baseMapper.selectCourseSchedulingById(id);
    }

    @Override
    public Map<String, Integer> getCourseSchedulingCourseCount(CourseSchedulingQuery query) {

        Map<String, Integer> map = new HashMap<>();

        QueryWrapper<CourseSchedulingDO> queryWrapper = Wrappers.<CourseSchedulingDO>query()
                .in(query.getClassroomIdList() != null && query.getClassroomIdList().size() > 0, "classroom_id", query.getClassroomIdList())
                .in(query.getCourseIdList() != null && query.getCourseIdList().size() > 0, "course_id", query.getCourseIdList())
                .in(query.getTeacherIdList() != null && query.getTeacherIdList().size() > 0, "teacher_id", query.getTeacherIdList())
                .in(query.getClassesIdList() != null && query.getClassesIdList().size() > 0, "classes_id", query.getClassesIdList())
                .ge(StringUtils.isNotEmpty(query.getStartDate()), "date", query.getStartDate())
                .le(StringUtils.isNotEmpty(query.getEndDate()), "date", query.getEndDate())
                .groupBy("date")
                .orderByAsc("date");;
        List<Map<String, String>> list = baseMapper.selectCourseSchedulingCourseCount(queryWrapper);
        if (list != null && list.size() > 0) {
            list.forEach(item -> map.put(String.valueOf(item.get("date")), item.get("count") != null ? Integer.parseInt(String.valueOf(item.get("count"))) : 0));
        }

        return map;
    }

    @Override
    public List<CourseSchedulingReportVO> getReportTeacherCount(String startDate, String endDate) {
        return baseMapper.selectReportTeacherCount(startDate, endDate);
    }

    @Override
    public List<CourseSchedulingReportVO> getReportClassesCount(String startDate, String endDate) {
        return baseMapper.selectReportClassesCount(startDate, endDate);
    }

    @Override
    public List<CourseSchedulingReportVO> getReportCourseCount(String startDate, String endDate) {
        return baseMapper.selectReportCourseCount(startDate, endDate);
    }

    @Override
    @Transactional
    public boolean saveCourseScheduling(CourseSchedulingSaveDTO saveDTO) {
        campusSchedules.lock();

        check(null, saveDTO.getClassroomId(), saveDTO.getTeacherId(), saveDTO.getClassesId(),saveDTO.getDate(), saveDTO.getAttendTime(), saveDTO.getFinishTime());

        CourseSchedulingDO dataObj = AbstractCourseSchedulingConverter.INSTANCE.saveDto2DO(saveDTO);

        return save(dataObj);
    }

    @Override
    @Transactional
    public void batchSaveCourseScheduling(CourseSchedulingBatchSaveDTO saveDTO) {
        campusSchedules.lock();
        validateDuration(saveDTO.getAttendTime(), saveDTO.getFinishTime());

        List<Integer> weekList = saveDTO.getWeekList();
        LocalDate startDate = saveDTO.getStartDate();
        LocalDate endDate = saveDTO.getEndDate();
        List<LocalDate> dateList = new ArrayList<>();
        while (startDate.compareTo(endDate) <= 0) {
            if (weekList.contains(startDate.getDayOfWeek().getValue())) {
                dateList.add(startDate);
            }
            startDate = startDate.plusDays(1);
        }

        if (dateList.isEmpty()) {
            throw new BusinessException("日期范围内没有匹配的上课日期");
        }
        List<CourseSchedulingListVO> voList = baseMapper.selectCourseSchedulingList(Wrappers.<CourseSchedulingDO>query()
                .eq("cs.classroom_id",saveDTO.getClassroomId())
                .in("cs.date", dateList)
                .orderByAsc("cs.date, cs.attend_time"));
        Set<String> errorSet = new HashSet<>();
        for (CourseSchedulingListVO vo : voList) {
            if (isTimeConflict(saveDTO.getAttendTime(), saveDTO.getFinishTime(), vo.getAttendTime(), vo.getFinishTime())) {
                errorSet.add(String.format("%s %s-%s %s %s %s %s", vo.getDate(), vo.getAttendTime(), vo.getFinishTime(), vo.getClassroomName(), vo.getCourseName(), vo.getTeacherName(), vo.getClassesName()));
            }
        }

        List<CourseSchedulingListVO> teacherVoList = baseMapper.selectCourseSchedulingList(Wrappers.<CourseSchedulingDO>query()
                .eq("cs.teacher_id", saveDTO.getTeacherId())
                .in("cs.date", dateList)
                .orderByAsc("cs.date, cs.attend_time"));
        for (CourseSchedulingListVO vo : teacherVoList) {
            if (isTimeConflict(saveDTO.getAttendTime(), saveDTO.getFinishTime(), vo.getAttendTime(), vo.getFinishTime())) {
                errorSet.add(String.format("%s %s-%s %s %s %s %s", vo.getDate(), vo.getAttendTime(), vo.getFinishTime(), vo.getClassroomName(), vo.getCourseName(), vo.getTeacherName(), vo.getClassesName()));
            }
        }

        List<CourseSchedulingListVO> classesVoList = baseMapper.selectCourseSchedulingList(Wrappers.<CourseSchedulingDO>query()
                .eq("cs.classes_id", saveDTO.getClassesId())
                .in("cs.date", dateList)
                .orderByAsc("cs.date, cs.attend_time"));
        for (CourseSchedulingListVO vo : classesVoList) {
            if (isTimeConflict(saveDTO.getAttendTime(), saveDTO.getFinishTime(), vo.getAttendTime(), vo.getFinishTime())) {
                errorSet.add(String.format("%s %s-%s %s %s %s %s", vo.getDate(), vo.getAttendTime(), vo.getFinishTime(), vo.getClassroomName(), vo.getCourseName(), vo.getTeacherName(), vo.getClassesName()));
            }
        }

        if (errorSet.size() > 0) {
            throw new BusinessException(ErrorCodeEnum.BUSINESS_COURSE_SCHEDULING_DATE_CONFLICT.getCode(), errorSet, "检测到排课时间冲突", null);
        }

        List<CourseSchedulingDO> doList = new ArrayList<>();
        for (LocalDate date : dateList) {
            //CourseSchedulingDO dataObj = AbstractCourseSchedulingConverter.INSTANCE.batchSaveDto2DO(saveDTO);
            CourseSchedulingDO dataObj = new CourseSchedulingDO();
            dataObj.setClassroomId(saveDTO.getClassroomId());
            dataObj.setCourseId( saveDTO.getCourseId() );
            dataObj.setTeacherId( saveDTO.getTeacherId() );
            dataObj.setClassesId( saveDTO.getClassesId() );
            dataObj.setAttendTime( saveDTO.getAttendTime() );
            dataObj.setFinishTime( saveDTO.getFinishTime() );

            dataObj.setDate(date);
            doList.add(dataObj);
        }

        saveBatch(doList);
    }

    @Override
    @Transactional
    public boolean updateCourseSchedulingTimeById(Long id, CourseSchedulingTimeUpdateDTO updateDTO) {

        campusSchedules.lock();
        CourseSchedulingDO detailDO = legacyDraft(id);
        check(id, detailDO.getClassroomId(), detailDO.getTeacherId(), detailDO.getClassesId(),updateDTO.getDate(), updateDTO.getAttendTime(), updateDTO.getFinishTime());

        CourseSchedulingDO dataObj = AbstractCourseSchedulingConverter.INSTANCE.timeUpdateDto2DO(updateDTO);
        dataObj.setId(id);

        return updateById(dataObj);
    }

    @Override
    @Transactional
    public boolean updateCourseSchedulingById(Long id, CourseSchedulingSaveDTO saveDTO) {
        campusSchedules.lock();
        legacyDraft(id);

        check(id, saveDTO.getClassroomId(), saveDTO.getTeacherId(), saveDTO.getClassesId(),saveDTO.getDate(), saveDTO.getAttendTime(), saveDTO.getFinishTime());

        CourseSchedulingDO dataObj = AbstractCourseSchedulingConverter.INSTANCE.saveDto2DO(saveDTO);
        dataObj.setId(id);

        return updateById(dataObj);
    }

    @Override
    @Transactional
    public boolean removeCourseSchedulingById(Long id) {
        campusSchedules.lock();
        legacyDraft(id);
        return removeById(id);
    }

    @Override
    @Transactional
    public void removeCourseSchedulingByIdList(List<Long> idList) {
        if (idList.isEmpty()) {
            return;
        }
        campusSchedules.lock();
        idList.forEach(this::legacyDraft);
        remove(Wrappers.<CourseSchedulingDO>lambdaUpdate()
                .in(CourseSchedulingDO::getId, idList));
    }

    private void check(Long id, Long classroomId, Long teacherId, Long classesId, LocalDate date, LocalTime attendTime, LocalTime finishTime) {
        validateDuration(attendTime, finishTime);

        List<CourseSchedulingListVO> classroomVoList = baseMapper.selectCourseSchedulingList(Wrappers.<CourseSchedulingDO>query()
                .ne(id != null, "cs.id", id)
                .eq("cs.classroom_id", classroomId)
                .eq("cs.date", date.format(DateTimeFormatter.ofPattern("yyyy-MM-dd")))
                .orderByAsc("cs.attend_time"));
        for (CourseSchedulingListVO vo : classroomVoList) {
            /**
             * 同一教室不能同时上多节课
             */
            if (isTimeConflict(attendTime, finishTime, vo.getAttendTime(), vo.getFinishTime())) {
                throw new BusinessException(String.format("教室时间冲突，冲突信息【%s %s-%s %s %s %s】",
                        vo.getDate(), vo.getAttendTime(), vo.getFinishTime(), vo.getClassroomName(), vo.getCourseName(), vo.getTeacherName(), vo.getClassesName()));
            }
        }

        List<CourseSchedulingListVO> teacherVoList = baseMapper.selectCourseSchedulingList(Wrappers.<CourseSchedulingDO>query()
                .ne(id != null, "cs.id", id)
                .eq("cs.teacher_id", teacherId)
                .eq("cs.date", date.format(DateTimeFormatter.ofPattern("yyyy-MM-dd")))
                .orderByAsc("cs.attend_time"));
        for (CourseSchedulingListVO vo : teacherVoList) {
            /**
             * 同一老师不能同时上多节课
             */
            if (isTimeConflict(attendTime, finishTime, vo.getAttendTime(), vo.getFinishTime())) {
                throw new BusinessException(String.format("老师时间冲突，冲突信息【%s %s-%s %s %s %s】",
                        vo.getDate(), vo.getAttendTime(), vo.getFinishTime(), vo.getClassroomName(), vo.getCourseName(), vo.getTeacherName()));
            }
        }

        List<CourseSchedulingListVO> classesVoList = baseMapper.selectCourseSchedulingList(Wrappers.<CourseSchedulingDO>query()
                .ne(id != null, "cs.id", id)
                .eq("cs.classes_id", classesId)
                .eq("cs.date", date.format(DateTimeFormatter.ofPattern("yyyy-MM-dd")))
                .orderByAsc("cs.attend_time"));
        for (CourseSchedulingListVO vo : classesVoList) {
            /**
             * 同一老师不能同时上多节课
             */
            if (isTimeConflict(attendTime, finishTime, vo.getAttendTime(), vo.getFinishTime())) {
                throw new BusinessException(String.format("班级时间冲突，冲突信息【%s %s-%s %s %s %s】",
                        vo.getDate(), vo.getAttendTime(), vo.getFinishTime(), vo.getClassroomName(), vo.getCourseName(), vo.getClassesName()));
            }
        }
    }

    private CourseSchedulingDO legacyDraft(Long id) {
        CourseSchedulingDO row = getById(id);
        if (row == null || row.getBatchId() != null || !"DRAFT".equals(row.getStatus())) {
            throw new BusinessException("请到排课批次调整草案，已发布记录须通过调课审批变更");
        }
        return row;
    }

    private void validateDuration(LocalTime start, LocalTime finish) {
        java.time.Duration duration = java.time.Duration.between(start, finish);
        if (duration.compareTo(java.time.Duration.ofMinutes(1)) < 0 || duration.compareTo(java.time.Duration.ofMinutes(240)) > 0) {
            throw new BusinessException("课时时长须在 1—240 分钟以内");
        }
    }

    private boolean isTimeConflict(LocalTime attendTime1, LocalTime finishTime1, LocalTime attendTime2, LocalTime finishTime2) {
        if (attendTime2 == null || finishTime2 == null) {
            throw new BusinessException("已有课表数据不完整，请先修正时间");
        }
        return attendTime1.isBefore(finishTime2) && attendTime2.isBefore(finishTime1);
    }
}
