package com.xxj.aibilling.common.config;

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
    public OpenAPI aiBillingOpenApi() {
        return new OpenAPI().info(new Info()
                .title("ai-billing API")
                .description("AI 用量与成本治理台")
                .version("1.0.0"));
    }
}
