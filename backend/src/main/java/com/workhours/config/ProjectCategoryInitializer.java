package com.workhours.config;

import com.workhours.service.ProjectCategoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(3)
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.init", name = "enabled", havingValue = "true", matchIfMissing = true)
public class ProjectCategoryInitializer implements CommandLineRunner {

    private final ProjectCategoryService projectCategoryService;

    @Override
    public void run(String... args) {
        projectCategoryService.ensureDefaults();
    }
}
