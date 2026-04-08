package com.workhours.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "app.init")
public class AppInitProperties {
    private boolean enabled = true;
}
