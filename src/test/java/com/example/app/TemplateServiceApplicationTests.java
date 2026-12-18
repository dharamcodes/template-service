package com.example.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.app.common.BaseTestSetup;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class TemplateServiceApplicationTests extends BaseTestSetup {

    @Test
    void contextLoads() {
        assertThat(mockMvc).isNotNull();
    }
}
