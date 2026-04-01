package com.fundadvisor;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

import com.fundadvisor.config.AppProperties;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@SpringBootApplication
@MapperScan("com.fundadvisor")
@EnableScheduling
@EnableConfigurationProperties(AppProperties.class)
public class FundAdvisorApplication {

    public static void main(String[] args) {
        SpringApplication application = new SpringApplication(FundAdvisorApplication.class);
        application.setDefaultProperties(loadDotEnvDefaults());
        application.run(args);
    }

    private static Map<String, Object> loadDotEnvDefaults() {
        Map<String, Object> values = new LinkedHashMap<String, Object>();
        Path envPath = Paths.get(".env");
        if (!Files.exists(envPath)) {
            return values;
        }
        try {
            List<String> lines = Files.readAllLines(envPath, StandardCharsets.UTF_8);
            for (String rawLine : lines) {
                String line = rawLine == null ? "" : rawLine.trim();
                if (line.isEmpty() || line.startsWith("#") || !line.contains("=")) {
                    continue;
                }
                int index = line.indexOf('=');
                String key = line.substring(0, index).trim();
                String value = line.substring(index + 1).trim();
                if ((value.startsWith("\"") && value.endsWith("\"")) || (value.startsWith("'") && value.endsWith("'"))) {
                    value = value.substring(1, value.length() - 1);
                }
                if (!value.isEmpty() && System.getenv(key) == null && System.getProperty(key) == null) {
                    values.put(key, value);
                }
            }
        } catch (IOException ignored) {
        }
        return values;
    }
}
