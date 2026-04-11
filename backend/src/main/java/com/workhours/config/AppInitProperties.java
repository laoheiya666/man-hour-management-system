package com.workhours.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "app.init")
public class AppInitProperties {

    private boolean enabled = true;

    /**
     * local：空库时写入演示账号与示例业务数据（配合 app.mock-data）。<br>
     * deploy：空库时仅创建管理员账号，不写入演示/测试业务数据。
     */
    private String runMode = "local";

    /**
     * {@code run-mode=deploy} 且用户表为空时，管理员初始密码（生产建议用环境变量覆盖，见 application-prod.yml）。
     */
    private String deployAdminInitialPassword = "admin123";

    public boolean isDeployMode() {
        return runMode != null && "deploy".equalsIgnoreCase(runMode.trim());
    }

    public boolean isLocalMode() {
        return !isDeployMode();
    }
}
