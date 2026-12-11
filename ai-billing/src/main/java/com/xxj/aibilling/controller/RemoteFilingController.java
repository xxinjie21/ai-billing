package com.xxj.aibilling.controller;

import com.xxj.aibilling.common.annotation.OperationLog;
import com.xxj.aibilling.common.annotation.Permission;
import com.xxj.aibilling.common.domain.Result;
import com.xxj.aibilling.common.enums.Role;
import com.xxj.aibilling.common.utils.UserHolder;
import com.xxj.aibilling.service.IRemoteFilingService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

@RestController
@RequestMapping("/remote-filing")
@RequiredArgsConstructor
@Permission({Role.PATIENT, Role.ADMIN})
public class RemoteFilingController {

    private final IRemoteFilingService filingService;

    public static class FileRequest {
        @NotBlank public String insuredCity;
        @NotBlank public String treatmentCity;
        public Long treatmentHospitalId;
    }

    @OperationLog("异地就医备案")
    @PostMapping("/file")
    public Result file(@Valid @RequestBody FileRequest req) {
        return filingService.file(UserHolder.getUserId(), req.insuredCity, req.treatmentCity, req.treatmentHospitalId);
    }

    @OperationLog("取消备案")
    @PostMapping("/cancel/{filingId}")
    public Result cancel(@PathVariable Long filingId) {
        return filingService.cancel(filingId);
    }

    @OperationLog("查询备案")
    @GetMapping("/my")
    public Result myFilings() {
        return filingService.myFilings(UserHolder.getUserId());
    }
}
