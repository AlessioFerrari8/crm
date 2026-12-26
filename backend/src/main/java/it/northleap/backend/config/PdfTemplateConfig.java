package it.northleap.backend.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.standard.StandardDialect;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.StringTemplateResolver;

@Configuration
public class PdfTemplateConfig {

    @Bean
    public TemplateEngine pdfTemplateEngine() {
        StringTemplateResolver resolver = new StringTemplateResolver();
        resolver.setTemplateMode(TemplateMode.HTML);
        // niente cache: un template modificato dalla UI deve avere effetto al primo click
        // su "anteprima", non dopo un restart
        resolver.setCacheable(false);
        StandardDialect dialect = new StandardDialect();
        dialect.setVariableExpressionEvaluator(new ReadOnlyExpressionEvaluator());
        TemplateEngine engine = new TemplateEngine();
        engine.setDialect(dialect);
        engine.setTemplateResolver(resolver);
        return engine;
    }
}
