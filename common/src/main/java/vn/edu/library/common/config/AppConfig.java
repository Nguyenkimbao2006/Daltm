package vn.edu.library.common.config;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Loads configuration from external config.properties (or classpath fallback) with system property overrides.
 */
public final class AppConfig {
    private final Properties props = new Properties();

    private AppConfig(Properties props) {
        this.props.putAll(props);
    }

    public static AppConfig load() {
        return load(Path.of("config.properties"));
    }

    public static AppConfig load(Path externalPath) {
        Properties props = new Properties();
        try (InputStream cp = AppConfig.class.getClassLoader().getResourceAsStream("config.properties")) {
            if (cp != null) {
                props.load(cp);
            }
        } catch (IOException ignored) {
        }
        if (externalPath != null && Files.exists(externalPath)) {
            try (InputStream fis = new FileInputStream(externalPath.toFile())) {
                props.load(fis);
            } catch (IOException e) {
                throw new IllegalStateException("Failed to load config file: " + externalPath, e);
            }
        }
        return new AppConfig(props);
    }

    public String getString(String key, String defaultValue) {
        String sys = System.getProperty(key);
        if (sys != null && !sys.isBlank()) {
            return sys.trim();
        }
        String val = props.getProperty(key);
        return (val != null) ? val.trim() : defaultValue;
    }

    public int getInt(String key, int defaultValue) {
        String val = getString(key, null);
        if (val == null || val.isBlank()) {
            return defaultValue;
        }
        return Integer.parseInt(val);
    }

    public long getLong(String key, long defaultValue) {
        String val = getString(key, null);
        if (val == null || val.isBlank()) {
            return defaultValue;
        }
        return Long.parseLong(val);
    }

    public boolean getBoolean(String key, boolean defaultValue) {
        String val = getString(key, null);
        if (val == null || val.isBlank()) {
            return defaultValue;
        }
        return Boolean.parseBoolean(val);
    }

    public void setOverride(String key, String value) {
        props.setProperty(key, value);
    }
}
