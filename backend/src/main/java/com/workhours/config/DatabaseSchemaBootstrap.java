package com.workhours.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

/**
 * 首次连接：若当前库中不存在业务表，则执行 classpath:db/bootstrap.sql 建表（不删除已有数据）。
 */
@Component
@Order(1)
@ConditionalOnProperty(prefix = "app.init", name = "enabled", havingValue = "true", matchIfMissing = true)
public class DatabaseSchemaBootstrap implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DatabaseSchemaBootstrap.class);

    private final DataSource dataSource;

    public DatabaseSchemaBootstrap(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void run(String... args) throws Exception {
        try (Connection c = dataSource.getConnection()) {
            if (usersTableExists(c)) {
                log.info("检测到已有数据表，跳过自动建表（users 表已存在）。");
                return;
            }
            log.info("未检测到业务表，执行 db/bootstrap.sql 初始化表结构…");
            EncodedResource er = new EncodedResource(
                    new ClassPathResource("db/bootstrap.sql"),
                    StandardCharsets.UTF_8);
            ScriptUtils.executeSqlScript(c, er);
            log.info("数据库表结构初始化完成。");
        }
    }

    private boolean usersTableExists(Connection c) throws Exception {
        String schema = c.getCatalog();
        if (schema == null || schema.isBlank()) {
            try (PreparedStatement ps = c.prepareStatement("SELECT DATABASE()");
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    schema = rs.getString(1);
                }
            }
        }
        if (schema == null || schema.isBlank()) {
            return false;
        }
        String sql = "SELECT 1 FROM information_schema.tables WHERE table_schema = ? AND table_name = 'users' LIMIT 1";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, schema);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }
}
