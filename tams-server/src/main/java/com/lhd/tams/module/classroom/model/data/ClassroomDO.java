package com.lhd.tams.module.classroom.model.data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("t_classroom")
public class ClassroomDO {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private String code;

    /**
     * 名称
     */
    private String name;

    private Integer capacity;

    private String roomType;

    /**
     * 停启用状态
     */
    private Integer enableState;
}
