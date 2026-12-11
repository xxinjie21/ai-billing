package com.xxj.aibilling.controller;

import com.xxj.aibilling.common.annotation.OperationLog;
import com.xxj.aibilling.common.annotation.Permission;
import com.xxj.aibilling.common.domain.PageDTO;
import com.xxj.aibilling.common.domain.Result;
import com.xxj.aibilling.common.enums.Role;
import com.xxj.aibilling.common.utils.UserHolder;
import com.xxj.aibilling.service.IDoctorService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/doctor")
@RequiredArgsConstructor
@Permission({Role.HOSPITAL, Role.ADMIN})
public class DoctorController {

    private final IDoctorService doctorService;

    @OperationLog("查询本院医生")
    @GetMapping("/list")
    public Result list(PageDTO pageDTO, @RequestParam(required = false) String keyword) {
        return doctorService.listByHospital(UserHolder.requireHospitalId(), pageDTO, keyword);
    }
}
