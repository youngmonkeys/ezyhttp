package com.tvd12.ezyhttp.server.thymeleaf;

import ognl.ASTConst;
import ognl.ASTCtor;
import ognl.ASTEval;
import ognl.ASTMap;
import ognl.ASTMethod;
import ognl.ASTStaticField;
import ognl.ASTStaticMethod;
import ognl.ASTVarRef;
import ognl.Node;
import ognl.Ognl;
import ognl.OgnlException;
import org.thymeleaf.context.IExpressionContext;
import org.thymeleaf.exceptions.TemplateProcessingException;
import org.thymeleaf.standard.expression.IStandardVariableExpression;
import org.thymeleaf.standard.expression.IStandardVariableExpressionEvaluator;
import org.thymeleaf.standard.expression.StandardExpressionExecutionContext;

public class ThymeleafContentExpressionEvaluator
    implements IStandardVariableExpressionEvaluator {

    private final IStandardVariableExpressionEvaluator evaluator;

    private static final String CONTEXT_VARIABLE = "#ctx";
    private static final String CLASS_MAP_PREFIX = "#@";
    private static final String GET_CONFIGURATION_METHOD = "getConfiguration";

    public ThymeleafContentExpressionEvaluator(
        IStandardVariableExpressionEvaluator evaluator
    ) {
        this.evaluator = evaluator;
    }

    @Override
    public Object evaluate(
        IExpressionContext context,
        IStandardVariableExpression expression,
        StandardExpressionExecutionContext executionContext
    ) {
        String expressionText = expression.getExpression();
        if (expressionText != null) {
            validateExpression(expressionText);
        }
        return evaluator.evaluate(context, expression, executionContext);
    }

    private void validateExpression(String expression) {
        Object node;
        try {
            node = Ognl.parseExpression(expression);
        } catch (OgnlException e) {
            return;
        }
        if (containsForbiddenNode(node)) {
            throw new TemplateProcessingException(
                "Expression is forbidden in content template: \"" +
                    expression + "\""
            );
        }
    }

    private boolean containsForbiddenNode(Object value) {
        if (!(value instanceof Node)) {
            return false;
        }
        Node node = (Node) value;
        if (isForbiddenNode(node)) {
            return true;
        }
        for (int i = 0; i < node.jjtGetNumChildren(); ++i) {
            if (containsForbiddenNode(node.jjtGetChild(i))) {
                return true;
            }
        }
        return false;
    }

    private boolean isForbiddenNode(Node node) {
        if (node instanceof ASTStaticMethod
            || node instanceof ASTStaticField
            || node instanceof ASTCtor
            || node instanceof ASTEval
        ) {
            return true;
        }
        if (node instanceof ASTConst) {
            return ((ASTConst) node).getValue() instanceof Node;
        }
        if (node instanceof ASTMap) {
            return node.toString().startsWith(CLASS_MAP_PREFIX);
        }
        if (node instanceof ASTMethod) {
            return GET_CONFIGURATION_METHOD.equals(
                ((ASTMethod) node).getMethodName()
            );
        }
        return node instanceof ASTVarRef
            && CONTEXT_VARIABLE.equals(node.toString());
    }
}
