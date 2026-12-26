package it.northleap.backend.config;

import ognl.*;
import org.thymeleaf.context.IExpressionContext;
import org.thymeleaf.exceptions.TemplateProcessingException;
import org.thymeleaf.standard.expression.IStandardVariableExpression;
import org.thymeleaf.standard.expression.IStandardVariableExpressionEvaluator;
import org.thymeleaf.standard.expression.OGNLVariableExpressionEvaluator;
import org.thymeleaf.standard.expression.StandardExpressionExecutionContext;

import java.util.Set;

// Le espressioni dei template di stampe e campagne: le scrive un utente ma girano sul server. Thymeleaf blocca java.* e poco altro, e
// con le classi delle librerie (Jsoup, PDFBox, OGNL stesso) un template leggeva e scriveva file, chiamava la rete interna e stampava le
// variabili d'ambiente. Qui si guarda l'albero dell'espressione e passa solo quello che serve a leggere il modello: niente classi, niente
// costruttori, niente assegnazioni, e metodi solo da un elenco
class ReadOnlyExpressionEvaluator implements IStandardVariableExpressionEvaluator {

    private static final Set<Class<? extends Node>> NODES = Set.of(
            ASTChain.class, ASTProperty.class, ASTList.class, ASTTest.class, ASTIn.class, ASTNotIn.class);

    // le utilità di Thymeleaf che lavorano solo sui valori ricevuti. Fuori #ctx, #vars, #root e #this (sono il motore), #conversions (carica
    // classi per nome) e #locale (setDefault cambia la lingua a tutto il processo)
    private static final Set<String> UTILITIES = Set.of("#strings", "#numbers", "#bools", "#objects", "#arrays", "#lists", "#sets", "#maps",
            "#aggregates", "#dates", "#calendars", "#temporals", "#ids", "#messages", "#uris");

    // sui valori del modello: solo metodi che leggono
    private static final Set<String> METHODS = Set.of("get", "getOrDefault", "containsKey", "containsValue", "keySet", "values", "entrySet",
            "getKey", "getValue", "size", "isEmpty", "contains", "indexOf", "length", "isBlank", "trim", "toUpperCase", "toLowerCase", "substring",
            "startsWith", "endsWith", "equals", "equalsIgnoreCase", "compareTo", "toString");

    private final IStandardVariableExpressionEvaluator ognl = new OGNLVariableExpressionEvaluator(true);

    @Override
    public Object evaluate(IExpressionContext context, IStandardVariableExpression expression, StandardExpressionExecutionContext execution) {
        String text = expression.getExpression();
        try {
            if (!isAllowed((Node) Ognl.parseExpression(text), null)) {
                throw new TemplateProcessingException("Espressione non consentita in un template: ${" + text + "}");
            }
        } catch (OgnlException e) {
            // senza causa: chi mostra l'errore prende il messaggio più interno, e quello di OGNL non dice quale espressione
            throw new TemplateProcessingException("Espressione non valida: ${" + text + "}");
        }
        return ognl.evaluate(context, expression, execution);
    }

    // target = quello che sta a sinistra del punto; null se non c'è, e allora un metodo sarebbe del motore
    private static boolean isAllowed(Node node, Node target) {
        boolean allowed = switch (node) {
            case ASTVarRef utility -> UTILITIES.contains(utility.toString());
            case ASTMethod method -> target instanceof ASTVarRef || target != null && METHODS.contains(method.getMethodName());
            case ASTConst constant -> !(constant.getValue() instanceof Node); // :[...] è codice travestito da costante
            case BooleanExpression comparison -> true;
            case NumericExpression arithmetic -> true;
            default -> NODES.contains(node.getClass());
        };
        for (int i = 0; allowed && i < node.jjtGetNumChildren(); i++) {
            allowed = isAllowed(node.jjtGetChild(i), node instanceof ASTChain && i > 0 ? node.jjtGetChild(i - 1) : null);
        }
        return allowed;
    }
}
