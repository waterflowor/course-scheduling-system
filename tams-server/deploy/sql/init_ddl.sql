set character set utf8mb4;
create table t_classroom
(
	id bigint auto_increment
		primary key,
	code varchar(30) unique null comment '教室编号',
	name varchar(30) default '' not null comment '名称',
	capacity int unsigned default 0 not null comment '座位数',
	room_type varchar(30) default '' not null comment '教室类型',
	enable_state int unsigned default 1 not null comment '停启用状态，1启用 2停用'
)
comment '教室';

create table t_color
(
	id bigint auto_increment comment 'id'
		primary key,
	name varchar(30) default '' not null comment '名称',
	value char(7) default '' not null comment '值'
)
comment '颜色';

create table t_course
(
	id bigint auto_increment comment 'id'
		primary key,
	name varchar(30) default '' not null comment '名称',
	enable_state int unsigned default 1 not null comment '停启用状态，1启用 2停用',
	duration int unsigned null comment '课程时长，单位分钟',
	total_hours decimal(6,1) unsigned null comment '课程总学时',
	content text null comment '课程说明',
	background_color char(7) default '' not null comment '背景颜色'
)
comment '课程';

create table t_classes
(
	id bigint auto_increment
		primary key,
	name varchar(50) default '' not null comment '班级名称',
	college varchar(100) default '' not null comment '所属学院',
	major varchar(100) default '' not null comment '所属专业',
	student_count int unsigned default 0 not null comment '班级人数',
	enable_state int unsigned default 1 not null comment '停启用状态，1启用 2停用'
)
comment '教学班';

create table t_course_scheduling
(
	id bigint auto_increment comment 'id'
		primary key,
	classroom_id bigint default 0 not null comment '教室id',
	course_id bigint default 0 not null comment '课程id',
	teacher_id bigint default 0 not null comment '教师id',
	classes_id bigint default 0 not null comment '教学班id',
	date date null comment '日期',
	attend_time time null comment '上课时间',
	finish_time time null comment '下课时间'
)
comment '排课';

create table t_school
(
	id bigint auto_increment comment 'id'
		primary key,
	名称 varchar(50) default '' not null comment '名称'
)
comment '学校';

create table t_teacher
(
	id bigint auto_increment comment 'id'
		primary key,
	name varchar(10) default '' not null comment '姓名',
	college varchar(100) default '' not null comment '所属学院',
	title varchar(50) default '' not null comment '职称',
	enable_state int unsigned default 1 not null comment '停启用状态，1启用 2停用'
)
comment '教师';


create table t_term (
    id bigint auto_increment primary key,
    code varchar(30) not null unique,
    name varchar(100) not null,
    start_date date not null,
    end_date date not null
);

create table t_teaching_task (
    id bigint auto_increment primary key,
    term_id bigint not null,
    course_id bigint not null,
    teacher_id bigint not null,
    classes_id bigint not null,
    college varchar(100) not null,
    total_hours decimal(6,1) unsigned not null,
    duration int unsigned not null,
    first_week int unsigned not null,
    last_week int unsigned not null,
    weekdays varchar(13) not null,
    teaching_mode varchar(60) not null,
    status varchar(16) not null,
    review_note varchar(500) null,
    created_at datetime not null default current_timestamp,
    unique key uq_task_class (term_id, course_id, classes_id),
    foreign key (term_id) references t_term(id),
    foreign key (course_id) references t_course(id),
    foreign key (teacher_id) references t_teacher(id),
    foreign key (classes_id) references t_classes(id)
);

create table t_scheduling_batch (
    id bigint auto_increment primary key,
    term_id bigint not null unique,
    status varchar(16) not null,
    slot_starts varchar(250) not null,
    classroom_ids text not null,
    published_at datetime null,
    foreign key (term_id) references t_term(id)
);

create table t_batch_task (
    batch_id bigint not null,
    task_id bigint not null,
    failure_reason varchar(500) null,
    primary key (batch_id, task_id),
    foreign key (batch_id) references t_scheduling_batch(id),
    foreign key (task_id) references t_teaching_task(id)
);

alter table t_course_scheduling
    add batch_id bigint null,
    add task_id bigint null,
    add status varchar(16) not null default 'DRAFT',
    add created_at datetime not null default current_timestamp,
    add index idx_schedule_date_status (date, status),
    add index idx_schedule_batch_status (batch_id, status),
    add foreign key (batch_id) references t_scheduling_batch(id),
    add foreign key (task_id) references t_teaching_task(id);

create table t_schedule_change (
    id bigint auto_increment primary key,
    record_id bigint not null,
    replacement_id bigint null,
    new_date date not null,
    new_attend_time time not null,
    new_classroom_id bigint not null,
    reason varchar(500) not null,
    status varchar(16) not null,
    review_note varchar(500) null,
    created_at datetime not null default current_timestamp,
    foreign key (record_id) references t_course_scheduling(id),
    foreign key (replacement_id) references t_course_scheduling(id),
    foreign key (new_classroom_id) references t_classroom(id)
);

create table t_scheduling_audit (
    id bigint auto_increment primary key,
    actor varchar(150) not null,
    action varchar(40) not null,
    target_id bigint null,
    created_at datetime not null default current_timestamp
);

create table t_schedule_lock (
    id int primary key
);
insert into t_schedule_lock(id) values (1);

