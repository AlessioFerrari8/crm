package it.northleap.backend.i18n;

import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

// i testi del server, codice -> frase con segnaposto {nome}. Ogni area ha i suoi file messages/<area>_it.properties e
// messages/<area>_en.properties (UTF-8): si leggono tutti all'avvio, senza elencarli da nessuna parte
@Component
public class Messages {

    private final Map<String, Map<String, String>> texts = Map.of("it", new HashMap<>(), "en", new HashMap<>());

    public Messages() throws IOException {
        for (Map.Entry<String, Map<String, String>> language : texts.entrySet()) {
            Resource[] files = new PathMatchingResourcePatternResolver()
                    .getResources("classpath*:messages/*_" + language.getKey() + ".properties");
            for (Resource file : files) {
                Properties properties = new Properties();
                try (Reader in = new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8)) {
                    properties.load(in);
                }
                properties.stringPropertyNames().forEach(code -> {
                    if (language.getValue().put(code, properties.getProperty(code)) != null) {
                        throw new IllegalStateException("Message declared twice: " + code + " in " + file.getFilename());
                    }
                });
            }
        }
    }

    // un codice senza testo torna com'è: meglio un codice a schermo che un errore nell'errore
    public String text(String code, Map<String, ?> params, String language) {
        String text = texts.getOrDefault(language, Map.of()).get(code);
        if (text == null) text = texts.get(RequestLanguage.DEFAULT).get(code);
        if (text == null) return code;
        for (Map.Entry<String, ?> param : params.entrySet()) {
            text = text.replace("{" + param.getKey() + "}", String.valueOf(param.getValue()));
        }
        return text;
    }

    Map<String, String> all(String language) {
        return texts.get(language);
    }
}
