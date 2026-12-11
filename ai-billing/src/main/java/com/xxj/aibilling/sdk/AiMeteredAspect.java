package com.xxj.aibilling.sdk;

import com.xxj.aibilling.common.utils.UserHolder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.util.Map;

/**
 * {@link AiMetered} 的执行切面。
 *
 * <p>职责只有三步：放行原方法 → 从返回值里读 token → 交给采集器异步上报。
 * 任何一步出问题都只记日志，不改变业务返回。</p>
 *
 * <p>token 读取顺序：先按注解指定的字段名从 Map / POJO getter 取；
 * 取不到时按字符数粗估（中文约 1 token/字，英文约 1 token/4 字符，这里统一按 1.5 字符 ≈ 1 token
 * 的保守口径），保证「没接敏感 token 统计的调用方」也有数据，而不是完全空白。</p>
 */
@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class AiMeteredAspect {

    private final AiUsageCollector collector;

    /** 粗估口径：每 1.5 个字符算 1 token（偏保守，宁多不少）。 */
    private static final double CHARS_PER_TOKEN = 1.5;

    @Around("@annotation(metered)")
    public Object around(ProceedingJoinPoint joinPoint, AiMetered metered) throws Throwable {
        long start = System.currentTimeMillis();
        Object result;
        try {
            result = joinPoint.proceed();
        } catch (Throwable t) {
            // 业务异常时仍记录「已消耗 token」（模型往往已经跑完），但不吞异常
            meterQuietly(joinPoint, metered, null, start, t);
            throw t;
        }
        meterQuietly(joinPoint, metered, result, start, null);
        return result;
    }

    private void meterQuietly(ProceedingJoinPoint joinPoint, AiMetered metered,
                              Object result, long start, Throwable failure) {
        try {
            int promptTokens = readInt(result, metered.promptTokensField());
            int completionTokens = readInt(result, metered.completionTokensField());
            if (promptTokens == 0 && completionTokens == 0) {
                // 返回值里没有 token 字段：按入参/返回值字符数粗估，避免完全没有数据
                int chars = estimateChars(joinPoint.getArgs()) + estimateChars(result);
                completionTokens = (int) Math.ceil(chars / CHARS_PER_TOKEN);
            }
            String deptId = firstNonBlank(metered.deptId(), idOrEmpty(UserHolder.getHospitalId()));
            String userId = firstNonBlank(metered.userId(), idOrEmpty(UserHolder.getUserId()));

            collector.record(metered.feature(), metered.model(), deptId, userId,
                    promptTokens, completionTokens);

            log.debug("[AI 计量] {} 耗时 {}ms promptTokens={} completionTokens={} failed={}",
                    metered.feature(), System.currentTimeMillis() - start, promptTokens,
                    completionTokens, failure != null);
        } catch (Exception e) {
            // 双保险：采集器内部已吞异常，这里再兜一层，确保切面永不破坏业务
            log.warn("[AI 计量] 切面采集异常（忽略）：{}", e.toString());
        }
    }

    /** 从返回值读整数字段：支持 Map 与 POJO getter。 */
    private int readInt(Object target, String field) {
        if (target == null || field == null || field.isBlank()) {
            return 0;
        }
        if (target instanceof Map<?, ?> map) {
            Object value = map.get(field);
            return value instanceof Number number ? number.intValue() : 0;
        }
        try {
            String getterName = "get" + Character.toUpperCase(field.charAt(0)) + field.substring(1);
            Method getter = target.getClass().getMethod(getterName);
            Object value = getter.invoke(target);
            return value instanceof Number number ? number.intValue() : 0;
        } catch (ReflectiveOperationException ignored) {
            return 0;
        }
    }

    /** 估算对象（含集合/数组/dto）的字符量，用于兜底 token 粗估。 */
    private int estimateChars(Object value) {
        if (value == null) {
            return 0;
        }
        if (value instanceof CharSequence text) {
            return text.length();
        }
        if (value instanceof Map<?, ?> map) {
            int total = 0;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                total += estimateChars(entry.getKey()) + estimateChars(entry.getValue());
            }
            return total;
        }
        if (value instanceof Iterable<?> iterable) {
            int total = 0;
            for (Object item : iterable) {
                total += estimateChars(item);
            }
            return total;
        }
        if (value.getClass().isArray()) {
            int total = 0;
            for (Object item : (Object[]) value) {
                total += estimateChars(item);
            }
            return total;
        }
        return 0;
    }

    private String firstNonBlank(String first, String fallback) {
        if (first != null && !first.isBlank()) {
            return first;
        }
        return fallback == null ? "" : fallback;
    }

    /** ThreadLocal 里存的是 Long，转成上报用的字符串；未登录时给空串由下游兜底。 */
    private String idOrEmpty(Long id) {
        return id == null ? "" : id.toString();
    }
}