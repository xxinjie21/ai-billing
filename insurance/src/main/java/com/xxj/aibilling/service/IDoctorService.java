package com.xxj.aibilling.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.xxj.aibilling.common.domain.PageDTO;
import com.xxj.aibilling.common.domain.Result;
import com.xxj.aibilling.domain.po.Doctor;

public interface IDoctorService extends IService<Doctor> {
    Result listByHospital(Long hospitalId, PageDTO pageDTO, String keyword);
}
