package app.crm.modules;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

// le pagine di un modulo che non sono liste di record: con il modulo spento ogni metodo del controller risponde 404
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface RequireModule {
    String value();
}
