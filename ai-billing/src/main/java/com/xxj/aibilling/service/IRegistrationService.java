package com.xxj.aibilling.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.xxj.aibilling.common.domain.PageDTO;
import com.xxj.aibilling.common.domain.Result;
import com.xxj.aibilling.domain.po.Registration;

public interface IRegistrationService extends IService<Registration> {
    Result register(String idCard, Long hospitalId, String dept, String doctorName, Integer regType);
    Result myList(PageDTO pageDTO, Long hospitalId);
    Result hospitalList(Long hospitalId, PageDTO pageDTO);
}
