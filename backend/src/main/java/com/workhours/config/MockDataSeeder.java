package com.workhours.config;

import com.workhours.service.MockDataSeedService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 启动时写入测试用模拟数据（可关）。与 {@link DataInitializer} 独立：仅在配置开启且尚未写入过模拟项目时执行。
 */
@Component
@Order(5)
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.mock-data", name = "enabled", havingValue = "true")
public class MockDataSeeder implements CommandLineRunner {

    private final AppInitProperties appInitProperties;
    private final MockDataSeedService mockDataSeedService;

    @Override
    public void run(String... args) {
        if (!appInitProperties.isLocalMode()) {
            return;
        }
        mockDataSeedService.seedIfNeeded();
    }
}
