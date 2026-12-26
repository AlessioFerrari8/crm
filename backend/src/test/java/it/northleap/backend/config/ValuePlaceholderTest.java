package it.northleap.backend.config;

import it.northleap.backend.AbstractIntegrationTest;
import it.northleap.backend.services.QuoteAcceptService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.type.classreading.CachingMetadataReaderFactory;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Executable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

// Un "${app.quote.accept-secret" senza la graffa chiusa non è un errore per Spring: inietta il testo così com'è. Il segreto
// HMAC dei preventivi è stato una costante pubblica proprio per questo
class ValuePlaceholderTest extends AbstractIntegrationTest {

    @Autowired
    private QuoteAcceptService quoteAcceptService;

    @Test
    void ogni_value_ha_le_graffe_bilanciate() throws Exception {
        var readers = new CachingMetadataReaderFactory();
        List<String> broken = new ArrayList<>();
        int found = 0;
        for (Resource r : new PathMatchingResourcePatternResolver().getResources("classpath*:it/northleap/backend/**/*.class")) {
            Class<?> c = Class.forName(readers.getMetadataReader(r).getClassMetadata().getClassName(), false, getClass().getClassLoader());
            for (Value v : values(c)) {
                found++;
                if (count(v.value(), "${") != count(v.value(), "}")) broken.add(c.getSimpleName() + ": " + v.value());
            }
        }

        assertThat(broken).isEmpty();
        assertThat(found).as("la scansione deve trovare davvero i @Value").isGreaterThan(20);
    }

    @Test
    void il_segreto_dei_preventivi_e_quello_configurato() {
        Object secret = ReflectionTestUtils.getField((Object) AopTestUtils.getUltimateTargetObject(quoteAcceptService), "secret");

        assertThat(secret).isEqualTo("test-quote-accept-secret");
    }

    private static List<Value> values(Class<?> c) {
        Stream<Executable> executables = Stream.concat(Arrays.stream(c.getDeclaredConstructors()), Arrays.stream(c.getDeclaredMethods()));
        Stream<AnnotatedElement> params = executables.flatMap(e -> Arrays.stream(e.getParameters()));
        return Stream.concat(Arrays.stream(c.getDeclaredFields()), params)
                .map(e -> e.getAnnotation(Value.class)).filter(java.util.Objects::nonNull).toList();
    }

    private static int count(String s, String token) {
        return s.split(java.util.regex.Pattern.quote(token), -1).length - 1;
    }
}
