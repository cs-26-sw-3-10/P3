package cs_26_sw_3_10.P3Project.platform;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Collectors;

import org.springframework.boot.env.PropertySourceLoader;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.Resource;

/**
 * Læser .env som UTF-8. Springs egen indlæsning af .properties-filer bruger ISO-8859-1, så
 * æ, ø og å i fx klinikkens adresse ville blive forkerte.
 *
 * Spring finder klassen via META-INF/spring.factories og bruger den til filer, der importeres
 * med [.env] i application.yaml.
 */
public class EnvFileLoader implements PropertySourceLoader {

    @Override
    public String[] getFileExtensions() {
        return new String[] { "env" };
    }

    @Override
    public List<PropertySource<?>> load(String name, Resource resource) throws IOException {
        Properties properties = new Properties();
        try (Reader reader = new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8)) {
            properties.load(reader);
        }
        Map<String, Object> values = properties.stringPropertyNames().stream()
            .collect(Collectors.toMap(key -> key, properties::getProperty));
        return values.isEmpty() ? List.of() : List.of(new MapPropertySource(name, values));
    }
}
