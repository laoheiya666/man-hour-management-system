package com.workhours;

import com.workhours.config.AppInitProperties;
import com.workhours.config.AppStorageProperties;
import com.workhours.config.JwtProperties;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@MapperScan("com.workhours.mapper")
@EnableConfigurationProperties({JwtProperties.class, AppInitProperties.class, AppStorageProperties.class})
public class WorkhoursApplication {

    public static void main(String[] args) {
        SpringApplication.run(WorkhoursApplication.class, args);
    }
}
