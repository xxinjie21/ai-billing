package com.xxj.aibilling.sdk;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标注在「会调用大模型」的业务方法上，自动采集 token 用量并上报到 ai-billing。
 *
 * <p>接入成本就是加一行注解：</p>
 *
 * <pre>{@code
 * @AiMetered(feature = "tcm-qc", model = "gpt-4o")
 * public QcResult check(Record record) { ... }
 * }</pre>
 *
 * <p>额度归属（deptId / userId）默认从当前登录用户上下文取，取不到时用注解里的兜底值。</p>
 *
 * <p>约束：切面**异步**上报且吞掉异常，绝不影响业务主流程——计量是旁路，
 * 不能因为计量失败让业务调用失败。</p>
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface AiMetered {

    /** 功能标识，如 tcm-qc / med-qa / interpret。 */
    String feature();

    /** 模型名，用于查单价；空则按 default 价。 */
    String model() default "";

    /** 科室 ID 兜底值；为空时取登录上下文。 */
    String deptId() default "";

    /** 用户 ID 兜底值；为空时取登录上下文。 */
    String userId() default "";

    /**
     * 方法返回对象里承载 token 数的字段名。
     * 支持 Map 的 key 或 POJO 的 getter（如 getPromptTokens()）。
     */
    String promptTokensField() default "promptTokens";

    /** 方法返回对象里承载输出 token 数的字段名。 */
    String completionTokensField() default "completionTokens";
}