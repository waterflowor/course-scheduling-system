package com.lhd.tams.module.classroom.model.vo;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

@ApiModel(value = "教室列表返回结果")
@Data
public class ClassroomListVO {

    @ApiModelProperty(value = "id")
    private Long id;

    @ApiModelProperty(value = "教室编号")
    private String code;

    @ApiModelProperty(value = "名称")
    private String name;

    @ApiModelProperty(value = "座位数")
    private Integer capacity;

    @ApiModelProperty(value = "教室类型")
    private String roomType;

    @ApiModelProperty(value = "停启用状态")
    private Integer enableState;
}
