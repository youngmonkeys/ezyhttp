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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class ThymeleafContentExpressionEvaluator
    implements IStandardVariableExpressionEvaluator {

    private final IStandardVariableExpressionEvaluator evaluator;

    public static final int MAX_EXPRESSION_LENGTH = 10_000;
    public static final int MAX_BRACKET_DEPTH = 50;
    public static final int MAX_NODE_DEPTH = 100;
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
        if (expression.length() > MAX_EXPRESSION_LENGTH) {
            throw newTooComplexException(
                "length exceeds the limit: " + MAX_EXPRESSION_LENGTH
            );
        }
        if (isBracketDepthExceeded(expression)) {
            throw newTooComplexException(
                "bracket depth exceeds the limit: " + MAX_BRACKET_DEPTH
            );
        }
        boolean forbidden;
        try {
            forbidden = containsForbiddenNode(Ognl.parseExpression(expression));
        } catch (OgnlException e) {
            return;
        } catch (StackOverflowError e) {
            throw newTooComplexException("nested too deeply");
        }
        if (forbidden) {
            throw new TemplateProcessingException(
                "Expression is forbidden in content template: \"" +
                    expression + "\""
            );
        }
    }

    private boolean isBracketDepthExceeded(String expression) {
        int depth = 0;
        char quote = 0;
        int length = expression.length();
        for (int i = 0; i < length; ++i) {
            char ch = expression.charAt(i);
            if (quote != 0) {
                if (ch == '\\') {
                    ++i;
                } else if (ch == quote) {
                    quote = 0;
                }
            } else if (ch == '\'' || ch == '"' || ch == '`') {
                quote = ch;
            } else if (ch == '(' || ch == '[' || ch == '{') {
                if (++depth > MAX_BRACKET_DEPTH) {
                    return true;
                }
            } else if (ch == ')' || ch == ']' || ch == '}') {
                --depth;
            }
        }
        return false;
    }

    private boolean containsForbiddenNode(Object root) {
        if (!(root instanceof Node)) {
            return false;
        }
        int depth = 0;
        List<Node> nodes = Collections.singletonList((Node) root);
        while (!nodes.isEmpty()) {
            if (++depth > MAX_NODE_DEPTH) {
                throw newTooComplexException(
                    "node depth exceeds the limit: " + MAX_NODE_DEPTH
                );
            }
            List<Node> children = new ArrayList<>();
            for (Node node : nodes) {
                if (isForbiddenNode(node)) {
                    return true;
                }
                for (int i = 0; i < node.jjtGetNumChildren(); ++i) {
                    children.add(node.jjtGetChild(i));
                }
            }
            nodes = children;
        }
        return false;
    }

    private TemplateProcessingException newTooComplexException(String reason) {
        return new TemplateProcessingException(
            "Expression is too complex in content template: " + reason
        );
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
