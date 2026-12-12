package com.xxj.aibilling.domain.po;

import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName("operation_log")
public class OperationLog implements Serializable {
    private static final long serialVersionUID = 1L;
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String operation;
    private String method;
    private String params;
    private String result;
    private Long durationMs;
    private LocalDateTime createTime;

    /**
     * 供切面创建空日志实体：切面里注解与本实体同名，Java 不能同时 import 两个同名类型。
     *
     * <p>⚠️ 必须走本工厂而不是在切面里写完全限定名，否则同类名冲突会让调用方退回到冗长的
     * 全限定引用，后续重构漏改。</p>
     *
     * @return 空日志实体，字段由调用方填充
     */
    public static OperationLog newLog() {
        return new OperationLog();
    }
}
