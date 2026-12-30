package com.tvd12.ezyhttp.server.thymeleaf.test;

import com.tvd12.ezyhttp.server.core.view.TemplateResolver;
import com.tvd12.ezyhttp.server.core.view.View;
import com.tvd12.ezyhttp.server.core.view.ViewContext;
import com.tvd12.ezyhttp.server.thymeleaf.ThymeleafContentExpressionEvaluator;
import com.tvd12.ezyhttp.server.thymeleaf.ThymeleafViewContextBuilder;
import com.tvd12.test.assertion.Asserts;
import com.tvd12.test.reflect.MethodInvoker;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.thymeleaf.exceptions.TemplateProcessingException;
import org.thymeleaf.standard.expression.IStandardVariableExpression;
import org.thymeleaf.standard.expression.IStandardVariableExpressionEvaluator;
import org.thymeleaf.standard.expression.StandardExpressionExecutionContext;

import java.util.Arrays;
import java.util.Collections;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

public class ThymeleafContentExpressionEvaluatorTest {

    private final ViewContext viewContext = new ThymeleafViewContextBuilder()
        .templateResolver(TemplateResolver.builder().build())
        .build();

    @DataProvider
    public Object[][] allowedTemplates() {
        return new Object[][] {
            {"<p>[[${name}]]</p>", "<p>Dzung</p>"},
            {"<p>[[${1 + 1}]]</p>", "<p>2</p>"},
            {"<p th:text=\"${'Hello ' + name}\"></p>", "<p>Hello Dzung</p>"},
            {"<p th:if=\"${name != null}\">yes</p>", "<p>yes</p>"},
            {"<p th:if=\"${unknown != null}\">yes</p>", ""},
            {"<p th:text=\"${name.length()}\"></p>", "<p>5</p>"},
            {"<p th:text=\"${#strings.toUpperCase(name)}\"></p>", "<p>DZUNG</p>"},
            {"<p th:text=\"${user.name}\"></p>", "<p>Monkey</p>"},
            {"<p th:text=\"${user['name']}\"></p>", "<p>Monkey</p>"},
            {"<p th:object=\"${user}\" th:text=\"*{name}\"></p>", "<p>Monkey</p>"},
            {"<i th:each=\"item : ${items}\" th:text=\"${item}\"></i>",
                "<i>1</i><i>2</i><i>3</i>"},
            {"<p th:text=\"${#lists.size(items.{? #this > 1})}\"></p>", "<p>2</p>"},
            {"<p th:text=\"${'@a.B@c() new D() #ctx'}\"></p>",
                "<p>@a.B@c() new D() #ctx</p>"}
        };
    }

    @Test(dataProvider = "allowedTemplates")
    public void renderAllowedTemplateTest(String template, String expected) {
        // given
        // when
        String actual = viewContext.renderHtml(newView(template, ""));

        // then
        Asserts.assertEquals(actual, expected);
    }

    @DataProvider
    public Object[][] forbiddenExpressions() {
        return new Object[][] {
            {"@com.tvd12.ezyfox.io.EzyStrings@isBlank('')"},
            {"@com.tvd12.ezyfox.io.EzyStrings@EMPTY_STRING"},
            {"@java.lang.Math@max(1, 2)"},
            {"new com.tvd12.ezyfox.util.EzyMapBuilder()"},
            {"new java.lang.String('a')"},
            {"new int[] {1}"},
            {"#@java.util.LinkedHashMap@{'a' : 1}"},
            {"('1 + ' + '1')(null)"},
            {"#f = :[#this + 1], #f(1)"},
            {":[@java.lang.Math@max(1, 2)]"},
            {"name.concat(@java.lang.Math@max(1, 2))"},
            {"items.{@java.lang.Math@max(#this, 2)}"},
            {"items.{? @java.lang.Math@max(#this, 2) > 2}"},
            {"true ? @java.lang.Math@max(1, 2) : 0"},
            {"user[new java.lang.String('name')]"},
            {"{1, new java.lang.String('a')}"},
            {"#ctx"},
            {"#ctx.locale"},
            {"getConfiguration()"},
            {"#root.getConfiguration()"}
        };
    }

    @Test(dataProvider = "forbiddenExpressions")
    public void renderForbiddenExpressionTest(String expression) {
        assertForbidden("<p th:text=\"${" + expression + "}\"></p>", "");
        assertForbidden("<p th:utext=\"${" + expression + "}\"></p>", "");
        assertForbidden("<p>[[${" + expression + "}]]</p>", "");
        assertForbidden(
            "<p th:object=\"${user}\" th:text=\"*{" + expression + "}\"></p>",
            ""
        );
    }

    @Test
    public void renderForbiddenPreprocessedExpressionTest() {
        assertForbidden(
            "<p th:text=\"${__${expression}__}\"></p>",
            "@java.lang.Math@max(1, 2)"
        );
    }

    @Test
    public void renderInvalidExpressionTest() {
        // given
        View view = newView("<p th:text=\"${name +}\"></p>", "");

        // when
        Throwable e = renderAndCatch(view);

        // then
        Asserts.assertNotNull(e);
        Asserts.assertFalse(isForbiddenException(e));
    }

    @DataProvider
    public Object[][] nestedExpressions() {
        return new Object[][] {
            {repeat("(", 50) + "1" + repeat(")", 50), "1"},
            {repeat("!", 98) + "true", "true"},
            {"'" + repeat("(", 200) + "'", repeat("(", 200)},
            {"'\\'" + repeat("[", 200) + "'", "'" + repeat("[", 200)},
            {"1" + repeat(" + 1", 500), "501"}
        };
    }

    @Test(dataProvider = "nestedExpressions")
    public void evaluateNestedExpressionTest(
        String expression,
        String expected
    ) {
        // given
        // when
        String actual = viewContext.renderHtml(
            newView("<p th:utext=\"${" + expression + "}\"></p>", "")
        );

        // then
        Asserts.assertEquals(actual, "<p>" + expected + "</p>");
    }

    @DataProvider
    public Object[][] quotedBracketExpressions() {
        return new Object[][] {
            {"\"" + repeat("(", 200) + "\""},
            {"`" + repeat("[", 200) + "`"}
        };
    }

    @Test(dataProvider = "quotedBracketExpressions")
    public void evaluateQuotedBracketExpressionTest(String expressionText) {
        // given
        IStandardVariableExpressionEvaluator evaluator =
            mock(IStandardVariableExpressionEvaluator.class);
        IStandardVariableExpression expression =
            mock(IStandardVariableExpression.class);
        when(expression.getExpression()).thenReturn(expressionText);
        when(
            evaluator.evaluate(
                null,
                expression,
                StandardExpressionExecutionContext.NORMAL
            )
        ).thenReturn("result");
        ThymeleafContentExpressionEvaluator sut =
            new ThymeleafContentExpressionEvaluator(evaluator);

        // when
        Object actual = sut.evaluate(
            null,
            expression,
            StandardExpressionExecutionContext.NORMAL
        );

        // then
        Asserts.assertEquals(actual, "result");
    }

    @DataProvider
    public Object[][] tooComplexExpressions() {
        return new Object[][] {
            {repeat("(", 51) + "1" + repeat(")", 51), "bracket depth"},
            {repeat("(", 4000) + "1" + repeat(")", 4000), "bracket depth"},
            {repeat("{", 51) + "1" + repeat("}", 51), "bracket depth"},
            {repeat("user[", 51) + "1" + repeat("]", 51), "bracket depth"},
            {repeat("!", 200) + "true", "node depth"},
            {repeat("true ? 1 : ", 200) + "1", "node depth"},
            {repeat("!", 9000) + "true", "nested too deeply"},
            {"1" + repeat(" + 1", 5000), "length"}
        };
    }

    @Test(dataProvider = "tooComplexExpressions")
    public void evaluateTooComplexExpressionTest(
        String expressionText,
        String reason
    ) {
        // given
        IStandardVariableExpressionEvaluator evaluator =
            mock(IStandardVariableExpressionEvaluator.class);
        IStandardVariableExpression expression =
            mock(IStandardVariableExpression.class);
        when(expression.getExpression()).thenReturn(expressionText);
        ThymeleafContentExpressionEvaluator sut =
            new ThymeleafContentExpressionEvaluator(evaluator);

        // when
        Throwable e = Asserts.assertThrows(() ->
            sut.evaluate(
                null,
                expression,
                StandardExpressionExecutionContext.NORMAL
            )
        );

        // then
        Asserts.assertEqualsType(e, TemplateProcessingException.class);
        Asserts.assertTrue(
            e.getMessage().startsWith(
                "Expression is too complex in content template: " + reason
            )
        );
        verifyNoMoreInteractions(evaluator);
    }

    @Test
    public void renderTooDeeplyNestedTemplateTest() {
        // given
        String template = "<p th:text=\"" +
            repeat("(", 20000) + "1" + repeat(")", 20000) +
            "\"></p>";

        // when
        Throwable e = Asserts.assertThrows(() ->
            viewContext.renderHtml(newView(template, ""))
        );

        // then
        Asserts.assertEqualsType(e, TemplateProcessingException.class);
        Asserts.assertEquals(
            e.getMessage(),
            "Content template is nested too deeply"
        );
        Asserts.assertEquals(
            viewContext.renderHtml(newView("<p>[[${name}]]</p>", "")),
            "<p>Dzung</p>"
        );
    }

    private static String repeat(String value, int times) {
        return String.join("", Collections.nCopies(times, value));
    }

    @Test
    public void evaluateNullExpressionTest() {
        // given
        IStandardVariableExpression expression =
            mock(IStandardVariableExpression.class);
        IStandardVariableExpressionEvaluator evaluator =
            mock(IStandardVariableExpressionEvaluator.class);
        when(
            evaluator.evaluate(
                null,
                expression,
                StandardExpressionExecutionContext.NORMAL
            )
        ).thenReturn("result");
        ThymeleafContentExpressionEvaluator sut =
            new ThymeleafContentExpressionEvaluator(evaluator);

        // when
        Object actual = sut.evaluate(
            null,
            expression,
            StandardExpressionExecutionContext.NORMAL
        );

        // then
        Asserts.assertEquals(actual, "result");
    }

    @Test
    public void containsForbiddenNodeWithNotNodeTest() {
        // given
        ThymeleafContentExpressionEvaluator sut =
            new ThymeleafContentExpressionEvaluator(
                mock(IStandardVariableExpressionEvaluator.class)
            );

        // when
        boolean actual = MethodInvoker.create()
            .object(sut)
            .method("containsForbiddenNode")
            .param(Object.class, "not a node")
            .invoke(Boolean.class);

        // then
        Asserts.assertFalse(actual);
    }

    private void assertForbidden(String template, String expression) {
        // given
        View view = newView(template, expression);

        // when
        Throwable e = renderAndCatch(view);

        // then
        Asserts.assertNotNull(e);
        Asserts.assertTrue(isForbiddenException(e));
    }

    private Throwable renderAndCatch(View view) {
        try {
            viewContext.renderHtml(view);
            return null;
        } catch (Exception e) {
            return e;
        }
    }

    private boolean isForbiddenException(Throwable e) {
        Throwable cause = e;
        while (cause != null) {
            String message = cause.getMessage();
            if (message != null
                && message.contains("forbidden in content template")
            ) {
                return true;
            }
            cause = cause.getCause();
        }
        return false;
    }

    private View newView(String template, String expression) {
        return View.builder()
            .template(template)
            .addVariable("name", "Dzung")
            .addVariable("user", Collections.singletonMap("name", "Monkey"))
            .addVariable("items", Arrays.asList(1, 2, 3))
            .addVariable("expression", expression)
            .build();
    }
}
