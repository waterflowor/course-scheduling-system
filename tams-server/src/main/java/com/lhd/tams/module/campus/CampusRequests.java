package com.lhd.tams.module.campus;

import lombok.Data;

import javax.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public final class CampusRequests {
    private CampusRequests() {
    }

    @Data
    public static class Term {
        @NotBlank @Size(max = 30) private String code;
        @NotBlank @Size(max = 100) private String name;
        @NotNull private LocalDate startDate;
        @NotNull private LocalDate endDate;
    }

    @Data
    public static class Task {
        private Long termId;
        @NotNull private Long courseId;
        @NotNull private Long teacherId;
        @NotNull private Long classesId;
        @NotNull @DecimalMin("0.1") @Digits(integer = 5, fraction = 1) private BigDecimal totalHours;
        @NotNull @Min(1) @Max(240) private Integer duration;
        @NotNull @Min(1) private Integer firstWeek;
        @NotNull @Min(1) private Integer lastWeek;
        @NotEmpty @Size(max = 7) private List<@NotNull @Min(1) @Max(7) Integer> weekdays;
        @NotBlank @Size(max = 60) private String teachingMode;
    }

    @Data
    public static class Batch {
        @NotNull private Long termId;
        @NotEmpty private List<@NotNull Long> taskIds;
        @NotEmpty @Size(max = 32) private List<@NotNull LocalTime> slotStarts;
        @NotEmpty private List<@NotNull Long> classroomIds;
    }

    @Data
    public static class Placement {
        @NotNull private LocalDate date;
        @NotNull private LocalTime attendTime;
        @NotNull private Long classroomId;
    }

    @Data
    public static class ManualPlacement {
        @NotNull private LocalTime attendTime;
        @NotNull private Long classroomId;
    }

    @Data
    public static class Change {
        @NotNull private Long recordId;
        @NotNull private LocalDate newDate;
        @NotNull private LocalTime newAttendTime;
        @NotNull private Long newClassroomId;
        @NotBlank @Size(max = 500) private String reason;
    }

    @Data
    public static class Review {
        @NotNull private Boolean approved;
        @Size(max = 500) private String note;
    }
}
