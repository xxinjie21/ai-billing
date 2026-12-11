package com.xxj.aibilling.controller;

import com.xxj.aibilling.common.annotation.OperationLog;
import com.xxj.aibilling.common.annotation.Permission;
import com.xxj.aibilling.common.domain.PageDTO;
import com.xxj.aibilling.common.domain.Result;
import com.xxj.aibilling.common.enums.Role;
import com.xxj.aibilling.service.ICatalogService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 医保目录查询 Controller — 药品/诊疗/耗材
 *
 * @author xxj
 * @since 2026-07-18
 */
@RestController
@RequestMapping("/catalog")
@RequiredArgsConstructor
public class CatalogController {

    private final ICatalogService catalogService;

    @OperationLog("查询药品目录")
    @GetMapping("/drug/list")
    @Permission({Role.HOSPITAL, Role.MEDICAL, Role.ADMIN})
    public Result drugList(PageDTO pageDTO,
                           @RequestParam(required = false) String keyword) {
        return catalogService.drugList(pageDTO, keyword);
    }

    @OperationLog("查询诊疗目录")
    @GetMapping("/treatment/list")
    @Permission({Role.HOSPITAL, Role.MEDICAL, Role.ADMIN})
    public Result treatmentList(PageDTO pageDTO,
                                @RequestParam(required = false) String keyword) {
        return catalogService.treatmentList(pageDTO, keyword);
    }

    @OperationLog("查询耗材目录")
    @GetMapping("/consumable/list")
    @Permission({Role.HOSPITAL, Role.MEDICAL, Role.ADMIN})
    public Result consumableList(PageDTO pageDTO,
                                 @RequestParam(required = false) String keyword) {
        return catalogService.consumableList(pageDTO, keyword);
    }
}
