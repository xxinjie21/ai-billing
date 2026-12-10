package com.xxj.insurance.common.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI 元信息：接口文档 /v3/api-docs，Swagger UI /swagger-ui.html。
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI insuranceOpenApi() {
        return new OpenAPI().info(new Info()
                .title("医保核销系统 API")
                .description("医院医保结算、费用明细、批量申报与拨付")
                .version("1.0.0"));
    }
}
