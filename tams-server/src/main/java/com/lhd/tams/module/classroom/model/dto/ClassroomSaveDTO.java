package com.lhd.tams.module.classroom.model.dto;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

@ApiModel(value = "教室新增参数")
@Data
public class ClassroomSaveDTO {

    @ApiModelProperty(value = "教室编号")
    private String code;

    @ApiModelProperty(value = "名称")
    private String name;

    @ApiModelProperty(value = "座位数")
    private Integer capacity;

    @ApiModelProperty(value = "教室类型")
    private String roomType;
}
