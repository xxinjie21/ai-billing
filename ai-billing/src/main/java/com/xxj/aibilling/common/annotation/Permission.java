package com.xxj.aibilling.common.annotation;

import com.xxj.aibilling.common.enums.Role;

import java.lang.annotation.*;

@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface Permission {
    Role[] value();
}
