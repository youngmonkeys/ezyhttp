package com.tvd12.ezyhttp.server.graphql.test.scheme;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tvd12.ezyfox.util.EzyMapBuilder;
import com.tvd12.ezyhttp.server.graphql.data.GraphQLError;
import com.tvd12.ezyhttp.server.graphql.data.GraphQLField;
import com.tvd12.ezyhttp.server.graphql.exception.GraphQLObjectMapperException;
import com.tvd12.ezyhttp.server.graphql.json.GraphQLObjectMapperFactory;
import com.tvd12.ezyhttp.server.graphql.query.GraphQLQueryDefinition;
import com.tvd12.ezyhttp.server.graphql.scheme.GraphQLSchema;
import com.tvd12.ezyhttp.server.graphql.scheme.GraphQLSchemaParser;
import com.tvd12.test.assertion.Asserts;
import com.tvd12.test.reflect.FieldUtil;
import com.tvd12.test.reflect.MethodInvoker;
import com.tvd12.test.util.RandomUtil;
import org.testng.annotations.Test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Map;

public class GraphQLSchemaParserTest {

    @Test
    public void testStandardize1() {
        // given
        GraphQLSchemaParser parser = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        String query = "{}";

        // when
        GraphQLSchema schema = parser.parseQuery(query, Collections.emptyMap());
        System.out.println(schema.getQueryDefinitions().get(0).getName());

        // then
        Asserts.assertEquals(schema.getQueryDefinitions().size(), 1);
    }

    @Test
    public void testStandardize2() {
        // given
        GraphQLSchemaParser parser = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        String expectedQueryName = RandomUtil.randomShortAlphabetString();
        String query = "{" + expectedQueryName + "}";

        // when
        GraphQLSchema schema = parser.parseQuery(query, Collections.emptyMap());

        // then
        Asserts.assertEquals(schema.getQueryDefinitions().size(), 1);
        Asserts.assertEquals(schema.getQueryDefinitions().get(0).getName(), expectedQueryName);
    }

    @Test
    public void testStandardize3() {
        // given
        GraphQLSchemaParser parser = new GraphQLSchemaParser(
            new ObjectMapper()
        );

        String[] queries = {
            "{queryName}",
            "{ queryName}",
            "{queryName }",
            "{ queryName }",
            "{ \tqueryName\t}",
            "{ \tqueryName\t }",
            "{\t queryName \t}",
            "{ \t  \t   queryName    \t \t \t\t\t}",
            "{\n\tqueryName\n}",
            "{ queryName, }",
            "{ queryName+ }",
            "{ queryName\t }",
        };
        int numQueries = queries.length;
        GraphQLSchema[] schemas = new GraphQLSchema[numQueries];

        // when
        for (int i = 0; i < numQueries; ++i) {
            schemas[i] = parser.parseQuery(queries[i], Collections.emptyMap());
        }
        // then
        for (int i = 0; i < numQueries; ++i) {
            Asserts.assertEquals(schemas[i].getQueryDefinitions().size(), 1);
            Asserts.assertEquals(schemas[i].getQueryDefinitions().get(0).getName(), "queryName");
        }
    }

    @Test
    public void standardizeQueryWithLeadingSeparatorTest() {
        // given
        GraphQLSchemaParser parser = new GraphQLSchemaParser(
            new ObjectMapper()
        );

        // when
        GraphQLSchema schema = parser.parseQuery(
            ",{slug}",
            Collections.emptyMap()
        );

        // then
        Asserts.assertEquals(schema.getQueryDefinitions().size(), 1);
        Asserts.assertEquals(schema.getQueryDefinitions().get(0).getName(), "slug");
    }

    @Test
    public void standardizeQueryWithTrailingSeparatorTest() {
        // given
        GraphQLSchemaParser parser = new GraphQLSchemaParser(
            new ObjectMapper()
        );

        // when
        GraphQLSchema schema = parser.parseQuery(
            "{slug},",
            Collections.emptyMap()
        );

        // then
        Asserts.assertEquals(schema.getQueryDefinitions().size(), 1);
        Asserts.assertEquals(schema.getQueryDefinitions().get(0).getName(), "slug");
    }

    @Test
    public void testStandardize4() {
        // given
        GraphQLSchemaParser parser = new GraphQLSchemaParser(
            new ObjectMapper()
        );

        String[] queries = {
            "{queryName{field1 field2}}",
            "{queryName{field1+field2}}",
            "{queryName{field1,field2}}",
            " { queryName { field1 field2 } } ",
            " {\n\tqueryName {\n\t\tfield1\n\t\tfield2\n\t}\n}",
            "{ queryName  \t{field1\t \n \t + \n \t field2}  \t\n\t}",
            "query { queryName  \t{field1\t \n \t + \n \t field2}  \t\n\t}",
        };
        int numQueries = queries.length;
        GraphQLSchema[] schemas = new GraphQLSchema[numQueries];

        // when
        for (int i = 0; i < numQueries; ++i) {
            schemas[i] = parser.parseQuery(queries[i], Collections.emptyMap());
        }
        // then
        for (int i = 0; i < numQueries; ++i) {
            Asserts.assertEquals(schemas[i].getQueryDefinitions().size(), 1);
            Asserts.assertEquals(schemas[i].getQueryDefinitions().get(0).getName(), "queryName");
            Asserts.assertEquals(schemas[i].getQueryDefinitions().get(0).getFields().size(), 2);
        }
    }

    @Test
    public void testStandardize5() {
        // given
        GraphQLSchemaParser parser = new GraphQLSchemaParser(
            new ObjectMapper()
        );

        // when
        GraphQLSchema schema = parser.parseQuery(null, Collections.emptyMap());

        // then
        Asserts.assertEquals(schema.getQueryDefinitions().size(), 0);
    }


    @Test
    public void testParseSchema1() {
        // given
        GraphQLSchemaParser parser = new GraphQLSchemaParser(
            new ObjectMapper()
        );

        String[] queries = {
            "{q1{f1 f2{f21} f3{f31 f32}} q2}",
            "{q1{f1+f2{f21}+f3{f31+f32}}+q2}",
            "{q1{f1,f2{f21},f3{f31,f32}},q2}",
            "{q1{f1\tf2{f21}\tf3{f31\tf32}}\tq2}",
            "{q1{f1\nf2{f21}\nf3{f31\nf32}}\nq2}",
        };

        int numQueries = queries.length;
        GraphQLSchema[] schemas = new GraphQLSchema[numQueries];

        // when
        for (int i = 0; i < numQueries; ++i) {
            schemas[i] = parser.parseQuery(queries[i], Collections.emptyMap());
        }

        // then
        for (int i = 0; i < numQueries; ++i) {
            Asserts.assertEquals(schemas[i].getQueryDefinitions().size(), 2);
            Asserts.assertEquals(schemas[i].getQueryDefinitions().get(0).getName(), "q1");
            Asserts.assertEquals(schemas[i].getQueryDefinitions().get(1).getName(), "q2");
            Asserts.assertEquals(schemas[i].getQueryDefinitions().get(0).getFields().size(), 3);
            Asserts.assertEquals(schemas[i].getQueryDefinitions().get(0).getFields().get(0).getName(), "f1");
            Asserts.assertEquals(schemas[i].getQueryDefinitions().get(0).getFields().get(1).getName(), "f2");
            Asserts.assertEquals(schemas[i].getQueryDefinitions().get(0).getFields().get(2).getName(), "f3");
            Asserts.assertEquals(schemas[i].getQueryDefinitions().get(0).getFields().get(2).getFields().get(0).getName(), "f31");
            Asserts.assertEquals(schemas[i].getQueryDefinitions().get(0).getFields().get(2).getFields().get(1).getName(), "f32");
        }
    }

    @Test
    public void testParseSchema2() {
        // given
        GraphQLSchemaParser parser = new GraphQLSchemaParser(
            new ObjectMapper()
        );

        String query = "{q1 q2}";

        // when
        GraphQLSchema schema = parser.parseQuery(query, Collections.emptyMap());

        // then
        Asserts.assertEquals(schema.getQueryDefinitions().size(), 2);
        Asserts.assertEquals(schema.getQueryDefinitions().get(0).getName(), "q1");
        Asserts.assertEquals(schema.getQueryDefinitions().get(1).getName(), "q2");
    }

    @Test
    public void testZeroNameLength() {
        // given
        GraphQLSchemaParser parser = new GraphQLSchemaParser(
            new ObjectMapper()
        );

        String query = "{q1 q2{{}}}";

        // when
        GraphQLSchema schema = parser.parseQuery(query, Collections.emptyMap());

        // then
        Asserts.assertEquals(schema.getQueryDefinitions().size(), 2);
        Asserts.assertEquals(schema.getQueryDefinitions().get(0).getName(), "q1");
        Asserts.assertEquals(schema.getQueryDefinitions().get(1).getName(), "q2");
        Asserts.assertEquals(schema.getQueryDefinitions().get(1).getFields().get(0).getName(), null);
        Asserts.assertEquals(schema.getQueryDefinitions().get(1).getFields().get(0).getFields().get(0).getName(), null);
    }

    @Test
    public void testWithArguments() {
        // given
        ObjectMapper objectMapper = new ObjectMapper();
        objectMapper.configure(JsonParser.Feature.ALLOW_UNQUOTED_FIELD_NAMES, true);
        objectMapper.configure(JsonParser.Feature.ALLOW_SINGLE_QUOTES, true);
        GraphQLSchemaParser parser = new GraphQLSchemaParser(
            objectMapper
        );

        String query = "{q1(hello: 1) q2(world: 2, foo: {\"Hello\": \"World\"}, bar:[1, 2, 3]){value(animal: 1){}}}";

        // when
        GraphQLSchema schema = parser.parseQuery(query, Collections.emptyMap());

        // then
        Asserts.assertEquals(schema.getQueryDefinitions().size(), 2);
        Asserts.assertEquals(schema.getQueryDefinitions().get(0).getName(), "q1");
        Asserts.assertEquals(schema.getQueryDefinitions().get(1).getName(), "q2");
        Asserts.assertEquals(schema.getQueryDefinitions().get(1).getFields().get(0).getName(), "value");
        Asserts.assertEquals(schema.getQueryDefinitions().get(1).getFields().get(0).getFields().get(0).getName(), null);
        Asserts.assertEquals(
            schema.getQueryDefinitions().get(0).getArguments(),
            EzyMapBuilder.mapBuilder()
                .put("hello", 1)
                .toMap(),
            false
        );
        Asserts.assertEquals(
            schema.getQueryDefinitions().get(1).getArguments(),
            EzyMapBuilder.mapBuilder()
                .put("world", 2)
                .put(
                    "foo",
                    EzyMapBuilder.mapBuilder()
                        .put("Hello", "World")
                        .toMap()
                )
                .put(
                    "bar",
                    Arrays.asList(1, 2, 3)
                )
                .toMap(),
            false
        );
        Asserts.assertEquals(
            schema.getQueryDefinitions().get(1).getFields().get(0).getArguments(),
            EzyMapBuilder.mapBuilder()
                .put("animal", 1)
                .toMap(),
            false
        );
    }

    @Test
    public void parseQueryNormal() {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new GraphQLObjectMapperFactory().newObjectMapper()
        );

        // when
        GraphQLSchema schema = instance.parseQuery(
            "{me(id: 1){}}",
            Collections.emptyMap()
        );

        // then
        Asserts.assertEquals(
            schema.getQueryDefinitions().get(0).getArguments(),
            EzyMapBuilder.mapBuilder()
                .put("id", 1)
                .toMap(),
            false
        );
    }

    @Test
    public void parseQueryNormalWithArgs() {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new GraphQLObjectMapperFactory().newObjectMapper()
        );

        // when
        GraphQLSchema schema = instance.parseQuery(
            "{me(id:   1, name: {'value' : \"hello\"}, age: {value: $variable  , level:  $level   }){}}",
            EzyMapBuilder.mapBuilder()
                .put("variable", 33)
                .put("level", 2025)
                .toMap()
        );

        // then
        Asserts.assertEquals(
            schema.getQueryDefinitions().get(0).getArguments(),
            EzyMapBuilder.mapBuilder()
                .put("id", 1)
                .put(
                    "name",
                    EzyMapBuilder.mapBuilder()
                        .put("value", "hello")
                        .toMap()
                )
                .put(
                    "age",
                    EzyMapBuilder.mapBuilder()
                        .put("value", 33)
                        .put("level", 2025)
                        .toMap()
                )
                .toMap(),
            false
        );
    }

    @Test
    public void parseQueryNormalWithArgsSpecialCase() {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new GraphQLObjectMapperFactory().newObjectMapper()
        );

        // when
        GraphQLSchema schema = instance.parseQuery(
            "{me(id:   1, name: {'va\\\'lue' : \"he\\\"llo\"}, age: {value: $variable  , level:  $level   }){}}",
            EzyMapBuilder.mapBuilder()
                .put("variable", 33)
                .put("level", 2025)
                .toMap()
        );

        // then
        Asserts.assertEquals(
            schema.getQueryDefinitions().get(0).getArguments(),
            EzyMapBuilder.mapBuilder()
                .put("id", 1)
                .put(
                    "name",
                    EzyMapBuilder.mapBuilder()
                        .put("va\'lue", "he\"llo")
                        .toMap()
                )
                .put(
                    "age",
                    EzyMapBuilder.mapBuilder()
                        .put("value", 33)
                        .put("level", 2025)
                        .toMap()
                )
                .toMap(),
            false
        );
    }

    @Test
    public void parseQueryWithStringVariableSpecialChars() {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new GraphQLObjectMapperFactory().newObjectMapper()
        );

        // when
        GraphQLSchema schema = instance.parseQuery(
            "{me(name: $name){}}",
            Collections.singletonMap("name", "he\"l\\lo\nworld")
        );

        // then
        Asserts.assertEquals(
            schema.getQueryDefinitions().get(0).getArguments(),
            EzyMapBuilder.mapBuilder()
                .put("name", "he\"l\\lo\nworld")
                .toMap(),
            false
        );
    }

    @Test
    public void parseQueryWithVariablesInListAndNestedObject() {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new GraphQLObjectMapperFactory().newObjectMapper()
        );

        // when
        GraphQLSchema schema = instance.parseQuery(
            "{me(ids: [$id], filter: {name: $name}){}}",
            EzyMapBuilder.mapBuilder()
                .put("id", 1)
                .put("name", "Dzung")
                .toMap()
        );

        // then
        Asserts.assertEquals(
            schema.getQueryDefinitions().get(0).getArguments(),
            EzyMapBuilder.mapBuilder()
                .put("ids", Collections.singletonList(1))
                .put(
                    "filter",
                    EzyMapBuilder.mapBuilder()
                        .put("name", "Dzung")
                        .toMap()
                )
                .toMap(),
            false
        );
    }

    @Test
    public void replaceVariablePlaceholdersWithNullArgumentsTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new GraphQLObjectMapperFactory().newObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "replaceVariablePlaceholders",
            Map.class,
            Map.class,
            int.class
        );
        method.setAccessible(true);

        // when
        method.invoke(
            instance,
            null,
            Collections.singletonMap("id", 1),
            0
        );

        // then
        Asserts.assertTrue(true);
    }

    @Test
    public void replaceVariablePlaceholdersWithNullVariablesTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new GraphQLObjectMapperFactory().newObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "replaceVariablePlaceholders",
            Map.class,
            Map.class,
            int.class
        );
        method.setAccessible(true);
        Map<String, Object> arguments = EzyMapBuilder.mapBuilder()
            .put("id", 1)
            .toMap();

        // when
        method.invoke(
            instance,
            arguments,
            null,
            0
        );

        // then
        Asserts.assertEquals(
            arguments,
            EzyMapBuilder.mapBuilder()
                .put("id", 1)
                .toMap(),
            false
        );
    }

    @Test
    public void replaceVariablePlaceholdersWithListValueTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new GraphQLObjectMapperFactory().newObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "replaceVariablePlaceholders",
            Map.class,
            Map.class,
            int.class
        );
        method.setAccessible(true);
        Map<String, Object> arguments = EzyMapBuilder.mapBuilder()
            .put(
                "ids",
                Arrays.<Object>asList(
                    EzyMapBuilder.mapBuilder()
                        .put("__ezyhttp_graphql_variable__", "id")
                        .toMap()
                )
            )
            .toMap();

        // when
        method.invoke(
            instance,
            arguments,
            Collections.singletonMap("id", 1),
            0
        );

        // then
        Asserts.assertEquals(
            arguments,
            EzyMapBuilder.mapBuilder()
                .put("ids", Collections.singletonList(1))
                .toMap(),
            false
        );
    }

    @Test
    public void replaceVariablePlaceholdersWithNestedListValueTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new GraphQLObjectMapperFactory().newObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "replaceVariablePlaceholders",
            Map.class,
            Map.class,
            int.class
        );
        method.setAccessible(true);
        Map<String, Object> arguments = EzyMapBuilder.mapBuilder()
            .put(
                "filters",
                Arrays.<Object>asList(
                    EzyMapBuilder.mapBuilder()
                        .put(
                            "names",
                            Arrays.<Object>asList(
                                EzyMapBuilder.mapBuilder()
                                    .put("__ezyhttp_graphql_variable__", "name")
                                    .toMap()
                            )
                        )
                        .toMap()
                )
            )
            .toMap();

        // when
        method.invoke(
            instance,
            arguments,
            Collections.singletonMap("name", "Dzung"),
            0
        );

        // then
        Asserts.assertEquals(
            arguments,
            EzyMapBuilder.mapBuilder()
                .put(
                    "filters",
                    Collections.singletonList(
                        EzyMapBuilder.mapBuilder()
                            .put(
                                "names",
                                Collections.singletonList("Dzung")
                            )
                            .toMap()
                    )
                )
                .toMap(),
            false
        );
    }

    @Test
    public void replaceVariablePlaceholdersShouldPushMapItemInListTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new GraphQLObjectMapperFactory().newObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "replaceVariablePlaceholders",
            Map.class,
            Map.class,
            int.class
        );
        method.setAccessible(true);
        Map<String, Object> arguments = EzyMapBuilder.mapBuilder()
            .put(
                "filters",
                Arrays.<Object>asList(
                    EzyMapBuilder.mapBuilder()
                        .put(
                            "name",
                            EzyMapBuilder.mapBuilder()
                                .put("__ezyhttp_graphql_variable__", "name")
                                .toMap()
                        )
                        .toMap()
                )
            )
            .toMap();

        // when
        method.invoke(
            instance,
            arguments,
            Collections.singletonMap("name", "Dzung"),
            0
        );

        // then
        Asserts.assertEquals(
            arguments,
            EzyMapBuilder.mapBuilder()
                .put(
                    "filters",
                    Collections.singletonList(
                        EzyMapBuilder.mapBuilder()
                            .put("name", "Dzung")
                            .toMap()
                    )
                )
                .toMap(),
            false
        );
    }

    @Test
    public void replaceVariablePlaceholdersShouldPushListItemInListTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new GraphQLObjectMapperFactory().newObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "replaceVariablePlaceholders",
            Map.class,
            Map.class,
            int.class
        );
        method.setAccessible(true);
        Map<String, Object> arguments = EzyMapBuilder.mapBuilder()
            .put(
                "groups",
                Arrays.<Object>asList(
                    Arrays.<Object>asList(
                        EzyMapBuilder.mapBuilder()
                            .put("__ezyhttp_graphql_variable__", "id")
                            .toMap()
                    )
                )
            )
            .toMap();

        // when
        method.invoke(
            instance,
            arguments,
            Collections.singletonMap("id", 1),
            0
        );

        // then
        Asserts.assertEquals(
            arguments,
            EzyMapBuilder.mapBuilder()
                .put(
                    "groups",
                    Collections.singletonList(
                        Collections.singletonList(1)
                    )
                )
                .toMap(),
            false
        );
    }

    @Test
    public void replaceVariablePlaceholdersWithScalarListValueTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new GraphQLObjectMapperFactory().newObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "replaceVariablePlaceholders",
            Map.class,
            Map.class,
            int.class
        );
        method.setAccessible(true);
        Map<String, Object> arguments = EzyMapBuilder.mapBuilder()
            .put(
                "tags",
                Arrays.<Object>asList("java", 1, null)
            )
            .toMap();

        // when
        method.invoke(
            instance,
            arguments,
            Collections.singletonMap("id", 1),
            0
        );

        // then
        Asserts.assertEquals(
            arguments,
            EzyMapBuilder.mapBuilder()
                .put(
                    "tags",
                    Arrays.<Object>asList("java", 1, null)
                )
                .toMap(),
            false
        );
    }

    @Test
    public void getVariableValueWithStringVariableNameTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new GraphQLObjectMapperFactory().newObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "getVariableValue",
            Object.class,
            Map.class
        );
        method.setAccessible(true);
        Map<String, Object> placeholder = EzyMapBuilder.mapBuilder()
            .put("__ezyhttp_graphql_variable__", "id")
            .toMap();

        // when
        Object result = method.invoke(
            instance,
            placeholder,
            Collections.singletonMap("id", 1)
        );

        // then
        Asserts.assertEquals(result, 1);
    }

    @Test
    public void getVariableValueWithNonStringVariableNameTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new GraphQLObjectMapperFactory().newObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "getVariableValue",
            Object.class,
            Map.class
        );
        method.setAccessible(true);
        Map<String, Object> placeholder = EzyMapBuilder.mapBuilder()
            .put("__ezyhttp_graphql_variable__", 1)
            .toMap();

        // when
        Object result = method.invoke(
            instance,
            placeholder,
            Collections.singletonMap("id", 1)
        );

        // then
        Asserts.assertNull(result);
    }

    @Test
    public void parseQuerySubmitWorkReportWithOperationVariables() {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new GraphQLObjectMapperFactory().newObjectMapper()
        );
        String contentJson = "{\"items\":[{\"title\":\"Done\"}]}";
        String scheduleJson = "[{\"time\":\"09:00\",\"task\":\"Daily\"}]";
        String query =
            "query($reportType: String, $reportDate: String, " +
                "$employeeName: String, $username: String, " +
                "$email: String, $department: String, " +
                "$contentJson: String, $scheduleJson: String) {\n" +
                "    submit_work_report(" +
                "reportType: $reportType, " +
                "reportDate: $reportDate, " +
                "employeeName: $employeeName, " +
                "username: $username, " +
                "email: $email, " +
                "department: $department, " +
                "contentJson: $contentJson, " +
                "scheduleJson: $scheduleJson" +
                ") {\n" +
                "        success postId slug message\n" +
                "    }\n" +
                "}";

        // when
        GraphQLSchema schema = instance.parseQuery(
            query,
            EzyMapBuilder.mapBuilder()
                .put("reportType", "daily")
                .put("reportDate", "2026-06-26")
                .put("employeeName", "Dzung")
                .put("username", "dzung@example.com")
                .put("email", "dzung@example.com")
                .put("department", "")
                .put("contentJson", contentJson)
                .put("scheduleJson", scheduleJson)
                .toMap()
        );

        // then
        GraphQLField queryDefinition = schema.getQueryDefinitions().get(0);
        Asserts.assertEquals(schema.getQueryDefinitions().size(), 1);
        Asserts.assertEquals(queryDefinition.getName(), "submit_work_report");
        Asserts.assertEquals(
            queryDefinition.getArguments(),
            EzyMapBuilder.mapBuilder()
                .put("reportType", "daily")
                .put("reportDate", "2026-06-26")
                .put("employeeName", "Dzung")
                .put("username", "dzung@example.com")
                .put("email", "dzung@example.com")
                .put("department", "")
                .put("contentJson", contentJson)
                .put("scheduleJson", scheduleJson)
                .toMap(),
            false
        );
        Asserts.assertEquals(queryDefinition.getFields().size(), 4);
        Asserts.assertEquals(queryDefinition.getFields().get(0).getName(), "success");
        Asserts.assertEquals(queryDefinition.getFields().get(1).getName(), "postId");
        Asserts.assertEquals(queryDefinition.getFields().get(2).getName(), "slug");
        Asserts.assertEquals(queryDefinition.getFields().get(3).getName(), "message");
    }

    @Test
    public void parseQueryInvalidArgumentTest() {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );

        // when
        Throwable e = Asserts.assertThrows(() ->
            instance.parseQuery(
                "{me(hello: world){}}",
                Collections.emptyMap()
            )
        );

        // then
        Asserts.assertEqualsType(e, GraphQLObjectMapperException.class);
    }

    @Test
    public void parseQueryInvalidArgument2Test() {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );

        // when
        Throwable e = Asserts.assertThrows(() ->
            instance.parseQuery(
                "{me(hello: world}",
                Collections.emptyMap()
            )
        );

        // then
        Asserts.assertEqualsType(e, GraphQLObjectMapperException.class);
    }

    @Test
    public void parseQueryInvalidArgument3Test() {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );

        // when
        Throwable e = Asserts.assertThrows(() ->
            instance.parseQuery(
                "{me(hello: $world",
                Collections.singletonMap("hello", "world")
            )
        );

        // then
        Asserts.assertEqualsType(e, GraphQLObjectMapperException.class);
    }

    @Test
    public void parseQueryInvalidArgument3xTest() {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );

        StringBuilder argumentsBuilder = new StringBuilder();
        String query = "{me(hello: $";
        int queryLength = query.length();

        // when
        Integer i = MethodInvoker.create()
            .object(instance)
            .method("extractQueryArguments")
            .param(StringBuilder.class, argumentsBuilder)
            .param(String.class, query)
            .param(int.class, 0)
            .param(int.class, queryLength)
            .param(Map.class, Collections.singletonMap("hello", "world"))
            .invoke(Integer.class);

        // then
        Asserts.assertEquals(i, queryLength + 1);
    }

    @Test
    public void parseQueryInvalidArgument4Test() {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );

        // when
        Throwable e = Asserts.assertThrows(() ->
            instance.parseQuery(
                "{me(hello: '\"world)",
                Collections.emptyMap()
            )
        );

        // then
        Asserts.assertEqualsType(e, GraphQLObjectMapperException.class);
    }

    @Test
    public void parseQueryInvalidArgument5Test() {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );

        // when
        Throwable e = Asserts.assertThrows(() ->
            instance.parseQuery(
                "{me(hello: 'world)",
                Collections.emptyMap()
            )
        );

        // then
        Asserts.assertEqualsType(e, GraphQLObjectMapperException.class);
    }

    @Test
    public void parseQueryInvalidArgument6Test() {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );

        // when
        Throwable e = Asserts.assertThrows(() ->
            instance.parseQuery(
                "{me(hello: \"world)",
                Collections.emptyMap()
            )
        );

        // then
        Asserts.assertEqualsType(e, GraphQLObjectMapperException.class);
    }

    @Test
    public void parseQueryNoChildBeforeArgumentsTest() {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );

        // when
        Throwable e = Asserts.assertThrows(() ->
            instance.parseQuery(
                "(id: 1)",
                Collections.emptyMap()
            )
        );

        // then
        Asserts.assertEqualsType(e, GraphQLObjectMapperException.class);
        List<GraphQLError> errors = ((GraphQLObjectMapperException) e).getErrors();
        Asserts.assertEquals(errors.size(), 1);
        Asserts.assertEquals(errors.get(0).getMessage(), "there is no child");
    }

    @Test
    public void requireParentBuilderWithEmptyStackTest() {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        Deque<GraphQLField.Builder> stack = new ArrayDeque<>();

        // when
        final Method method;
        try {
            method = GraphQLSchemaParser.class.getDeclaredMethod(
                "peekFieldStackItemOrThrow",
                Deque.class,
                String.class
            );
        } catch (NoSuchMethodException ex) {
            throw new IllegalStateException(
                "method requireParentBuilder should exist",
                ex
            );
        }
        method.setAccessible(true);
        Throwable e = Asserts.assertThrows(() -> {
            try {
                method.invoke(
                    instance,
                    stack,
                    "there is no parent case curly brace close"
                );
            } catch (InvocationTargetException ex) {
                throw ex.getCause();
            }
        });

        // then
        Asserts.assertEqualsType(e, GraphQLObjectMapperException.class);
        List<GraphQLError> errors = ((GraphQLObjectMapperException) e).getErrors();
        Asserts.assertEquals(errors.size(), 1);
        Asserts.assertEquals(errors.get(0).getMessage(), "there is no parent case curly brace close");
    }

    @Test
    public void findOperationSelectionStartFromZeroTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "findOperationSelectionStart",
            String.class,
            int.class
        );
        method.setAccessible(true);

        // when
        Object result = method.invoke(
            instance,
            "{slug}",
            0
        );

        // then
        Asserts.assertEquals(result, 0);
    }

    @Test
    public void findOperationSelectionStartFromLengthTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "findOperationSelectionStart",
            String.class,
            int.class
        );
        method.setAccessible(true);
        String query = "query";

        // when
        Object result = method.invoke(
            instance,
            query,
            query.length()
        );

        // then
        Asserts.assertEquals(result, -1);
    }

    @Test
    public void findOperationSelectionStartShouldUseStartIndexTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "findOperationSelectionStart",
            String.class,
            int.class
        );
        method.setAccessible(true);

        // when
        Object result = method.invoke(
            instance,
            "{ignored} query {slug}",
            10
        );

        // then
        Asserts.assertEquals(result, 16);
    }

    @Test
    public void findOperationSelectionStartShouldIgnoreBracesInSingleQuotesTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "findOperationSelectionStart",
            String.class,
            int.class
        );
        method.setAccessible(true);

        // when
        Object result = method.invoke(
            instance,
            "query(arg: '{ignored}'){slug}",
            5
        );

        // then
        Asserts.assertEquals(result, 23);
    }

    @Test
    public void findOperationSelectionStartShouldIgnoreBracesInDoubleQuotesTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "findOperationSelectionStart",
            String.class,
            int.class
        );
        method.setAccessible(true);

        // when
        Object result = method.invoke(
            instance,
            "query(arg: \"{ignored}\"){slug}",
            5
        );

        // then
        Asserts.assertEquals(result, 23);
    }

    @Test
    public void findOperationSelectionStartShouldIgnoreEscapedSingleQuoteTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "findOperationSelectionStart",
            String.class,
            int.class
        );
        method.setAccessible(true);

        // when
        Object result = method.invoke(
            instance,
            "query(arg: 'it\\'s {ignored}'){slug}",
            5
        );

        // then
        Asserts.assertEquals(result, 29);
    }

    @Test
    public void findOperationSelectionStartShouldIgnoreEscapedDoubleQuoteTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "findOperationSelectionStart",
            String.class,
            int.class
        );
        method.setAccessible(true);

        // when
        Object result = method.invoke(
            instance,
            "query(arg: \"he\\\"llo {ignored}\"){slug}",
            5
        );

        // then
        Asserts.assertEquals(result, 31);
    }

    @Test
    public void findOperationSelectionStartShouldReturnMinusOneInOpenSingleQuoteTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "findOperationSelectionStart",
            String.class,
            int.class
        );
        method.setAccessible(true);

        // when
        Object result = method.invoke(
            instance,
            "query(arg: '{ignored}){slug}",
            5
        );

        // then
        Asserts.assertEquals(result, -1);
    }

    @Test
    public void findOperationSelectionStartShouldReturnMinusOneInOpenDoubleQuoteTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "findOperationSelectionStart",
            String.class,
            int.class
        );
        method.setAccessible(true);

        // when
        Object result = method.invoke(
            instance,
            "query(arg: \"{ignored}){slug}",
            5
        );

        // then
        Asserts.assertEquals(result, -1);
    }

    @Test
    public void findOperationSelectionStartShouldIgnoreBracesInParenthesesTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "findOperationSelectionStart",
            String.class,
            int.class
        );
        method.setAccessible(true);

        // when
        Object result = method.invoke(
            instance,
            "query(input: {id: 1}){slug}",
            5
        );

        // then
        Asserts.assertEquals(result, 21);
    }

    @Test
    public void findOperationSelectionStartShouldReturnMinusOneWhenBracesOnlyInParenthesesTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "findOperationSelectionStart",
            String.class,
            int.class
        );
        method.setAccessible(true);

        // when
        Object result = method.invoke(
            instance,
            "query(input: {id: 1})",
            5
        );

        // then
        Asserts.assertEquals(result, -1);
    }

    @Test
    public void removeQueryPrefixWithExactPrefixTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "removeQueryPrefix",
            String.class
        );
        method.setAccessible(true);

        // when
        Object result = method.invoke(
            instance,
            "query"
        );

        // then
        Asserts.assertEquals(result, "");
    }

    @Test
    public void removeQueryPrefixWithNonNameCharAfterPrefixTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "removeQueryPrefix",
            String.class
        );
        method.setAccessible(true);

        // when
        Object result = method.invoke(
            instance,
            "query{slug}"
        );

        // then
        Asserts.assertEquals(result, "{slug}");
    }

    @Test
    public void removeQueryPrefixWithOperationNameAndSelectionStartTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "removeQueryPrefix",
            String.class
        );
        method.setAccessible(true);

        // when
        Object result = method.invoke(
            instance,
            "query FindSlug($id: ID){slug}"
        );

        // then
        Asserts.assertEquals(result, "{slug}");
    }

    @Test
    public void removeQueryPrefixWithoutSelectionStartAfterPrefixTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "removeQueryPrefix",
            String.class
        );
        method.setAccessible(true);

        // when
        Object result = method.invoke(
            instance,
            "query FindSlug"
        );

        // then
        Asserts.assertEquals(result, " FindSlug");
    }

    @Test
    public void removeQueryPrefixWithLetterAfterPrefixTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "removeQueryPrefix",
            String.class
        );
        method.setAccessible(true);

        // when
        Object result = method.invoke(
            instance,
            "queryName{slug}"
        );

        // then
        Asserts.assertEquals(result, "queryName{slug}");
    }

    @Test
    public void removeQueryPrefixWithDigitAfterPrefixTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "removeQueryPrefix",
            String.class
        );
        method.setAccessible(true);

        // when
        Object result = method.invoke(
            instance,
            "query1{slug}"
        );

        // then
        Asserts.assertEquals(result, "query1{slug}");
    }

    @Test
    public void removeQueryPrefixWithUnderscoreAfterPrefixTest() throws Exception {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        Method method = GraphQLSchemaParser.class.getDeclaredMethod(
            "removeQueryPrefix",
            String.class
        );
        method.setAccessible(true);

        // when
        Object result = method.invoke(
            instance,
            "query_name{slug}"
        );

        // then
        Asserts.assertEquals(result, "query_name{slug}");
    }

    @Test
    public void parseQueryWithOperationNameTest() {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(new ObjectMapper());
        String query = "query GetMe{me{name}} query GetHero{hero{id}}";

        // when
        GraphQLSchema schema = instance.parseQuery(
            query,
            "GetMe",
            Collections.emptyMap()
        );

        // then
        List<GraphQLQueryDefinition> definitions = schema.getQueryDefinitions();
        Asserts.assertEquals(definitions.size(), 1);
        Asserts.assertEquals(definitions.get(0).getName(), "me");
    }

    @Test
    public void parseQueryWithOperationNameSelectSecondTest() {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(new ObjectMapper());
        String query = "query GetMe{me{name}} query GetHero{hero{id}}";

        // when
        GraphQLSchema schema = instance.parseQuery(
            query,
            "GetHero",
            Collections.emptyMap()
        );

        // then
        List<GraphQLQueryDefinition> definitions = schema.getQueryDefinitions();
        Asserts.assertEquals(definitions.size(), 1);
        Asserts.assertEquals(definitions.get(0).getName(), "hero");
    }

    @Test
    public void parseQueryWithUnknownOperationNameTest() {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(new ObjectMapper());
        String query = "query GetMe{me{name}}";

        // when
        Throwable e = Asserts.assertThrows(() ->
            instance.parseQuery(query, "GetUnknown", Collections.emptyMap())
        );

        // then
        Asserts.assertEqualsType(e, GraphQLObjectMapperException.class);
        List<GraphQLError> errors = ((GraphQLObjectMapperException) e).getErrors();
        Asserts.assertEquals(errors.size(), 1);
        Asserts.assertEquals(errors.get(0).getMessage(), "unknown operation named: GetUnknown");
    }

    @Test
    public void parseQueryWithNullOperationNameTest() {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(new ObjectMapper());
        String query = "query GetMe{me{name}}";

        // when — null operationName falls back to normal parsing
        GraphQLSchema schema = instance.parseQuery(
            query,
            null,
            Collections.emptyMap()
        );

        // then
        List<GraphQLQueryDefinition> definitions = schema.getQueryDefinitions();
        Asserts.assertEquals(definitions.size(), 1);
        Asserts.assertEquals(definitions.get(0).getName(), "me");
    }

    @Test
    public void parseQueryOperationNameSuffixOfAnotherShouldNotMatchTest() {
        // given — "GetMe" appears as suffix inside "SomeGetMe"; should skip it
        // and match the standalone "GetMe"
        GraphQLSchemaParser instance = new GraphQLSchemaParser(new ObjectMapper());
        String query = "query SomeGetMe{me{name}} query GetMe{user{id}}";

        // when
        GraphQLSchema schema = instance.parseQuery(
            query,
            "GetMe",
            Collections.emptyMap()
        );

        // then — matched the second operation, not the one ending in "GetMe"
        List<GraphQLQueryDefinition> definitions = schema.getQueryDefinitions();
        Asserts.assertEquals(definitions.size(), 1);
        Asserts.assertEquals(definitions.get(0).getName(), "user");
    }

    @Test
    public void parseQueryOperationNameAtStartOfStringTest() {
        // given — no "query" keyword prefix; nameIdx == 0
        GraphQLSchemaParser instance = new GraphQLSchemaParser(new ObjectMapper());
        String query = "GetMe{me{name}}";

        // when
        GraphQLSchema schema = instance.parseQuery(
            query,
            "GetMe",
            Collections.emptyMap()
        );

        // then
        List<GraphQLQueryDefinition> definitions = schema.getQueryDefinitions();
        Asserts.assertEquals(definitions.size(), 1);
        Asserts.assertEquals(definitions.get(0).getName(), "me");
    }

    @Test
    public void parseQueryOperationNamePrefixOfAnotherShouldNotMatchTest() {
        // given — "GetMe" is a prefix of "GetMeFull"; validSuffix check must reject it
        // and match the standalone "GetMe" that comes after
        GraphQLSchemaParser instance = new GraphQLSchemaParser(new ObjectMapper());
        String query = "query GetMeFull{me{name}} query GetMe{user{id}}";

        // when
        GraphQLSchema schema = instance.parseQuery(
            query,
            "GetMe",
            Collections.emptyMap()
        );

        // then — matched the standalone "GetMe", not "GetMeFull"
        List<GraphQLQueryDefinition> definitions = schema.getQueryDefinitions();
        Asserts.assertEquals(definitions.size(), 1);
        Asserts.assertEquals(definitions.get(0).getName(), "user");
    }

    @Test
    public void parseQueryOperationNameWithCharsBetweenNameAndBraceTest() {
        // given — "(id: 1)" sits between operation name and '{'; braceStart++ runs
        GraphQLSchemaParser instance = new GraphQLSchemaParser(new ObjectMapper());
        String query = "query GetMe(id: 1){me{name}}";

        // when
        GraphQLSchema schema = instance.parseQuery(
            query,
            "GetMe",
            Collections.emptyMap()
        );

        // then
        List<GraphQLQueryDefinition> definitions = schema.getQueryDefinitions();
        Asserts.assertEquals(definitions.size(), 1);
        Asserts.assertEquals(definitions.get(0).getName(), "me");
    }

    @Test
    public void parseQueryOperationNameWithUnclosedBracesTest() {
        // given — unclosed braces: for loop exhausts without depth reaching 0
        GraphQLSchemaParser instance = new GraphQLSchemaParser(new ObjectMapper());
        String query = "query GetMe{me{name";

        // when
        Throwable e = Asserts.assertThrows(() ->
            instance.parseQuery(query, "GetMe", Collections.emptyMap())
        );

        // then
        Asserts.assertEqualsType(e, GraphQLObjectMapperException.class);
        List<GraphQLError> errors = ((GraphQLObjectMapperException) e).getErrors();
        Asserts.assertEquals(errors.get(0).getMessage(), "unknown operation named: GetMe");
    }

    @Test
    public void parseQueryOperationNameAtEndWithoutSelectionSetTest() {
        // given — "GetMe" at end of string: afterName >= length → validSuffix=true
        // but braceStart loop finds no '{' → returns null → unknown operation
        GraphQLSchemaParser instance = new GraphQLSchemaParser(new ObjectMapper());
        String query = "query GetOther{other{id}} query GetMe";

        // when
        Throwable e = Asserts.assertThrows(() ->
            instance.parseQuery(query, "GetMe", Collections.emptyMap())
        );

        // then
        Asserts.assertEqualsType(e, GraphQLObjectMapperException.class);
        List<GraphQLError> errors = ((GraphQLObjectMapperException) e).getErrors();
        Asserts.assertEquals(errors.get(0).getMessage(), "unknown operation named: GetMe");
    }

    @Test
    public void parseQueryWithOperationNameAndNullQueryTest() {
        // given — null query with operationName; standardizeKeepOperationNames returns ""
        GraphQLSchemaParser instance = new GraphQLSchemaParser(new ObjectMapper());

        // when
        Throwable e = Asserts.assertThrows(() ->
            instance.parseQuery(null, "GetMe", Collections.emptyMap())
        );

        // then — "GetMe" not found in empty string
        Asserts.assertEqualsType(e, GraphQLObjectMapperException.class);
        List<GraphQLError> errors = ((GraphQLObjectMapperException) e).getErrors();
        Asserts.assertEquals(errors.get(0).getMessage(), "unknown operation named: GetMe");
    }

    @Test
    public void parseQueryExceedMaxLengthTest() {
        // given
        GraphQLSchemaParser parser = new GraphQLSchemaParser(
            new ObjectMapper(),
            10,
            20,
            100
        );

        // when
        Throwable e = Asserts.assertThrows(() ->
            parser.parseQuery("{me{id name friends}}", Collections.emptyMap())
        );

        // then
        Asserts.assertEqualsType(e, GraphQLObjectMapperException.class);
        List<GraphQLError> errors = ((GraphQLObjectMapperException) e).getErrors();
        Asserts.assertEquals(errors.get(0).getMessage(), "query length exceeds the limit: 10");
    }

    @Test
    public void parseQueryWithOperationNameExceedMaxLengthTest() {
        // given
        GraphQLSchemaParser parser = new GraphQLSchemaParser(
            new ObjectMapper(),
            10,
            20,
            100
        );

        // when
        Throwable e = Asserts.assertThrows(() ->
            parser.parseQuery("query GetMe {me{id}}", "GetMe", Collections.emptyMap())
        );

        // then
        Asserts.assertEqualsType(e, GraphQLObjectMapperException.class);
    }

    @Test
    public void parseQueryExceedMaxDepthTest() {
        // given
        GraphQLSchemaParser parser = new GraphQLSchemaParser(
            new ObjectMapper(),
            1000,
            3,
            100
        );

        // when
        GraphQLSchema schema = parser.parseQuery("{me{a{b}}}", Collections.emptyMap());
        Throwable e = Asserts.assertThrows(() ->
            parser.parseQuery("{me{a{b{c}}}}", Collections.emptyMap())
        );

        // then
        Asserts.assertEquals(schema.getQueryDefinitions().size(), 1);
        Asserts.assertEqualsType(e, GraphQLObjectMapperException.class);
        List<GraphQLError> errors = ((GraphQLObjectMapperException) e).getErrors();
        Asserts.assertEquals(errors.get(0).getMessage(), "query depth exceeds the limit: 3");
    }

    @Test
    public void parseDeeplyNestedQueryWithDefaultLimitsTest() {
        // given
        GraphQLSchemaParser parser = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        int depth = 20_000;
        StringBuilder builder = new StringBuilder("{");
        for (int i = 0; i < depth; ++i) {
            builder.append("a{");
        }
        for (int i = 0; i < depth; ++i) {
            builder.append('}');
        }
        builder.append('}');
        String query = builder.toString();

        // when
        long startTime = System.currentTimeMillis();
        Throwable e = Asserts.assertThrows(() ->
            parser.parseQuery(query, Collections.emptyMap())
        );
        long elapsedTime = System.currentTimeMillis() - startTime;

        // then
        Asserts.assertEqualsType(e, GraphQLObjectMapperException.class);
        List<GraphQLError> errors = ((GraphQLObjectMapperException) e).getErrors();
        Asserts.assertEquals(
            errors.get(0).getMessage(),
            "query depth exceeds the limit: " + GraphQLSchemaParser.DEFAULT_MAX_QUERY_DEPTH
        );
        Asserts.assertTrue(elapsedTime < 1000);
    }

    @Test
    public void parseQueryExceedMaxFieldsTest() {
        // given
        GraphQLSchemaParser parser = new GraphQLSchemaParser(
            new ObjectMapper(),
            1000,
            20,
            2
        );

        // when
        Throwable e = Asserts.assertThrows(() ->
            parser.parseQuery("{me{a b c}}", Collections.emptyMap())
        );

        // then
        Asserts.assertEqualsType(e, GraphQLObjectMapperException.class);
        List<GraphQLError> errors = ((GraphQLObjectMapperException) e).getErrors();
        Asserts.assertEquals(errors.get(0).getMessage(), "number of query fields exceeds the limit: 2");
    }

    @Test
    public void parseQueryWithLongFieldNameTest() {
        // given
        GraphQLSchemaParser parser = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        StringBuilder nameBuilder = new StringBuilder();
        for (int i = 0; i < 300; ++i) {
            nameBuilder.append('a');
        }
        String fieldName = nameBuilder.toString();

        // when
        GraphQLSchema schema = parser.parseQuery(
            "{me{" + fieldName + "}}",
            Collections.emptyMap()
        );

        // then
        Asserts.assertEquals(
            schema.getQueryDefinitions().get(0).getFields().get(0).getName(),
            fieldName
        );
    }

    @Test
    public void parseQueryWithRepeatedOperationNameTest() {
        // given
        GraphQLSchemaParser parser = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        StringBuilder builder = new StringBuilder("query");
        for (int i = 0; i < 45_000; ++i) {
            builder.append(" a");
        }
        String query = builder.toString();

        // when
        long startTime = System.currentTimeMillis();
        Throwable e = Asserts.assertThrows(() ->
            parser.parseQuery(query, "a", Collections.emptyMap())
        );
        long elapsedTime = System.currentTimeMillis() - startTime;

        // then
        Asserts.assertEqualsType(e, GraphQLObjectMapperException.class);
        List<GraphQLError> errors = ((GraphQLObjectMapperException) e).getErrors();
        Asserts.assertEquals(errors.get(0).getMessage(), "unknown operation named: a");
        Asserts.assertTrue(elapsedTime < 1000);
    }

    @Test
    public void parseQueryWithOperationNameInsideUnclosedBraceTest() {
        // given
        GraphQLSchemaParser parser = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        String query = "query A {me{id} query B {me{name}}";

        // when
        GraphQLSchema schema = parser.parseQuery(query, "B", Collections.emptyMap());

        // then
        GraphQLQueryDefinition queryDefinition = schema.getQueryDefinitions().get(0);
        Asserts.assertEquals(queryDefinition.getName(), "me");
        Asserts.assertEquals(queryDefinition.getFields().get(0).getName(), "name");
    }

    @Test
    public void parseQueryDefinitionsOverLimitTest() {
        // given
        GraphQLSchemaParser parser = new GraphQLSchemaParser(
            new ObjectMapper(),
            0,
            0,
            0,
            3
        );
        String[] queries = {
            "{a}{b}{c}{d}",
            "{a b c d}",
            "{a{id}}{b{id}}{c{id}}{d{id}}"
        };

        for (String query : queries) {
            // when
            Throwable e = Asserts.assertThrows(() ->
                parser.parseQuery(query, Collections.emptyMap())
            );

            // then
            Asserts.assertEqualsType(e, GraphQLObjectMapperException.class);
            List<GraphQLError> errors = ((GraphQLObjectMapperException) e).getErrors();
            Asserts.assertEquals(
                errors.get(0).getMessage(),
                "number of queries exceeds the limit: 3"
            );
        }
    }

    @Test
    public void parseQueryDefinitionsAtLimitTest() {
        // given
        GraphQLSchemaParser parser = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < GraphQLSchemaParser.DEFAULT_MAX_QUERY_DEFINITIONS; ++i) {
            builder.append("{q").append(i).append("{id}}");
        }

        // when
        GraphQLSchema schema = parser.parseQuery(
            builder.toString(),
            Collections.emptyMap()
        );

        // then
        Asserts.assertEquals(
            schema.getQueryDefinitions().size(),
            GraphQLSchemaParser.DEFAULT_MAX_QUERY_DEFINITIONS
        );
    }

    @Test
    public void parseManyQueryDefinitionsWithDefaultLimitsTest() {
        // given
        GraphQLSchemaParser parser = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < 20_000; ++i) {
            builder.append("{me}");
        }
        String query = builder.toString();

        // when
        long startTime = System.currentTimeMillis();
        Throwable e = Asserts.assertThrows(() ->
            parser.parseQuery(query, Collections.emptyMap())
        );
        long elapsedTime = System.currentTimeMillis() - startTime;

        // then
        Asserts.assertEqualsType(e, GraphQLObjectMapperException.class);
        List<GraphQLError> errors = ((GraphQLObjectMapperException) e).getErrors();
        Asserts.assertEquals(
            errors.get(0).getMessage(),
            "number of queries exceeds the limit: " +
                GraphQLSchemaParser.DEFAULT_MAX_QUERY_DEFINITIONS
        );
        Asserts.assertTrue(elapsedTime < 1000);
    }

    @Test
    public void parseNamedOperationQueryDefinitionsOverLimitTest() {
        // given
        GraphQLSchemaParser parser = new GraphQLSchemaParser(
            new ObjectMapper(),
            0,
            0,
            0,
            2
        );

        // when
        Throwable e = Asserts.assertThrows(() ->
            parser.parseQuery(
                "query GetAll{x{id} y{id} z{id}}",
                "GetAll",
                Collections.emptyMap()
            )
        );

        // then
        Asserts.assertEqualsType(e, GraphQLObjectMapperException.class);
        List<GraphQLError> errors = ((GraphQLObjectMapperException) e).getErrors();
        Asserts.assertEquals(
            errors.get(0).getMessage(),
            "number of queries exceeds the limit: 2"
        );
    }

    @Test
    public void createWithMaxQueryDefinitionsTest() {
        // given
        ObjectMapper objectMapper = new ObjectMapper();

        // when
        GraphQLSchemaParser defaultParser = new GraphQLSchemaParser(objectMapper);
        GraphQLSchemaParser zeroParser = new GraphQLSchemaParser(
            objectMapper,
            0,
            0,
            0,
            0
        );
        GraphQLSchemaParser negativeParser = new GraphQLSchemaParser(
            objectMapper,
            0,
            0,
            0,
            -1
        );
        GraphQLSchemaParser positiveParser = new GraphQLSchemaParser(
            objectMapper,
            0,
            0,
            0,
            5
        );

        // then
        Asserts.assertEquals(
            FieldUtil.getFieldValue(defaultParser, "maxQueryDefinitions"),
            GraphQLSchemaParser.DEFAULT_MAX_QUERY_DEFINITIONS
        );
        Asserts.assertEquals(
            FieldUtil.getFieldValue(zeroParser, "maxQueryDefinitions"),
            GraphQLSchemaParser.DEFAULT_MAX_QUERY_DEFINITIONS
        );
        Asserts.assertEquals(
            FieldUtil.getFieldValue(negativeParser, "maxQueryDefinitions"),
            GraphQLSchemaParser.DEFAULT_MAX_QUERY_DEFINITIONS
        );
        Asserts.assertEquals(
            FieldUtil.getFieldValue(positiveParser, "maxQueryDefinitions"),
            5
        );
    }

    @Test
    public void createWithZeroLimitsShouldUseDefaultLimitsTest() {
        // given
        ObjectMapper objectMapper = new ObjectMapper();

        // when
        GraphQLSchemaParser parser = new GraphQLSchemaParser(
            objectMapper,
            0,
            0,
            0
        );

        // then
        Asserts.assertEquals(
            FieldUtil.getFieldValue(parser, "maxQueryLength"),
            GraphQLSchemaParser.DEFAULT_MAX_QUERY_LENGTH
        );
        Asserts.assertEquals(
            FieldUtil.getFieldValue(parser, "maxQueryDepth"),
            GraphQLSchemaParser.DEFAULT_MAX_QUERY_DEPTH
        );
        Asserts.assertEquals(
            FieldUtil.getFieldValue(parser, "maxQueryFields"),
            GraphQLSchemaParser.DEFAULT_MAX_QUERY_FIELDS
        );
    }

    @Test
    public void createWithNegativeLimitsShouldUseDefaultLimitsTest() {
        // given
        ObjectMapper objectMapper = new ObjectMapper();

        // when
        GraphQLSchemaParser parser = new GraphQLSchemaParser(
            objectMapper,
            -1,
            -1,
            -1
        );

        // then
        Asserts.assertEquals(
            FieldUtil.getFieldValue(parser, "maxQueryLength"),
            GraphQLSchemaParser.DEFAULT_MAX_QUERY_LENGTH
        );
        Asserts.assertEquals(
            FieldUtil.getFieldValue(parser, "maxQueryDepth"),
            GraphQLSchemaParser.DEFAULT_MAX_QUERY_DEPTH
        );
        Asserts.assertEquals(
            FieldUtil.getFieldValue(parser, "maxQueryFields"),
            GraphQLSchemaParser.DEFAULT_MAX_QUERY_FIELDS
        );
    }

    @Test
    public void createWithPositiveLimitsShouldUseGivenLimitsTest() {
        // given
        ObjectMapper objectMapper = new ObjectMapper();

        // when
        GraphQLSchemaParser parser = new GraphQLSchemaParser(
            objectMapper,
            10,
            3,
            2
        );

        // then
        Asserts.assertEquals(FieldUtil.getFieldValue(parser, "maxQueryLength"), 10);
        Asserts.assertEquals(FieldUtil.getFieldValue(parser, "maxQueryDepth"), 3);
        Asserts.assertEquals(FieldUtil.getFieldValue(parser, "maxQueryFields"), 2);
    }

    @Test
    public void findCloseBraceIndexesWithUnmatchedCloseBraceTest() {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new ObjectMapper()
        );
        String query = "}{a}}";

        // when
        int[] answer = MethodInvoker.create()
            .object(instance)
            .method("findCloseBraceIndexes")
            .param(String.class, query)
            .invoke(int[].class);

        // then
        Asserts.assertEquals(
            Arrays.toString(answer),
            Arrays.toString(new int[] {-1, 3, -1, -1, -1})
        );
    }

    @Test
    public void parseQueryWithOperationNameAtMaxLengthTest() {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(new ObjectMapper());
        String operationName = String.join(
            "",
            Collections.nCopies(GraphQLSchemaParser.MAX_OPERATION_NAME_LENGTH, "a")
        );

        // when
        GraphQLSchema schema = instance.parseQuery(
            "query " + operationName + "{me{name}}",
            operationName,
            Collections.emptyMap()
        );

        // then
        Asserts.assertEquals(schema.getQueryDefinitions().size(), 1);
        Asserts.assertEquals(
            schema.getQueryDefinitions().get(0).getName(),
            "me"
        );
    }

    @Test
    public void parseQueryWithTooLongOperationNameTest() {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(new ObjectMapper());
        String operationName = String.join(
            "",
            Collections.nCopies(GraphQLSchemaParser.MAX_OPERATION_NAME_LENGTH + 1, "a")
        );

        // when
        Throwable e = Asserts.assertThrows(() ->
            instance.parseQuery(
                "query " + operationName + "{me{name}}",
                operationName,
                Collections.emptyMap()
            )
        );

        // then
        Asserts.assertEqualsType(e, GraphQLObjectMapperException.class);
        List<GraphQLError> errors = ((GraphQLObjectMapperException) e).getErrors();
        Asserts.assertEquals(
            errors.get(0).getMessage(),
            "operation name length exceeds the limit: 256"
        );
    }

    @Test
    public void parseQueryMergeSameNameFieldsTest() {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new GraphQLObjectMapperFactory().newObjectMapper()
        );
        String query = "{me{friends(first: 1){id bank{id}} name " +
            "friends{id name bank{code}}}}";

        // when
        GraphQLSchema schema = instance.parseQuery(query, Collections.emptyMap());

        // then
        GraphQLField me = schema.getQueryDefinitions().get(0);
        Asserts.assertEquals(
            me.toString(),
            "me, [friends({first=1}), [id, [], bank, [id, [], code, []], " +
                "name, []], name, []]"
        );
        Asserts.assertEquals(
            me.getField("friends").getFields().size(),
            3
        );
    }

    @Test
    public void parseQueryMergeManySameNameFieldsTest() {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(new ObjectMapper());
        String query = "{me{" +
            String.join(" ", Collections.nCopies(900, "friends{id}")) +
            "}}";

        // when
        GraphQLSchema schema = instance.parseQuery(query, Collections.emptyMap());

        // then
        GraphQLField me = schema.getQueryDefinitions().get(0);
        Asserts.assertEquals(me.getFields().size(), 1);
        Asserts.assertEquals(me.getField("friends").getFields().size(), 1);
    }

    @Test
    public void parseQueryWithMaxVariableUsagesTest() {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new GraphQLObjectMapperFactory().newObjectMapper()
        );
        String query = newVariableUsagesQuery(
            GraphQLSchemaParser.MAX_VARIABLE_USAGES - 1
        );

        // when
        GraphQLSchema schema = instance.parseQuery(
            query,
            Collections.singletonMap("v", 1)
        );

        // then
        GraphQLField me = schema.getQueryDefinitions().get(0);
        List<Object> values = me.getArgumentValue("a");
        Asserts.assertEquals(
            values.size(),
            GraphQLSchemaParser.MAX_VARIABLE_USAGES - 1
        );
        Asserts.assertEquals(values.get(0), 1);
    }

    @Test
    public void parseQueryWithTooManyVariableUsagesTest() {
        // given
        GraphQLSchemaParser instance = new GraphQLSchemaParser(
            new GraphQLObjectMapperFactory().newObjectMapper()
        );
        String query = newVariableUsagesQuery(
            GraphQLSchemaParser.MAX_VARIABLE_USAGES
        );

        // when
        Throwable e = Asserts.assertThrows(() ->
            instance.parseQuery(query, Collections.singletonMap("v", 1))
        );

        // then
        Asserts.assertEqualsType(e, GraphQLObjectMapperException.class);
        List<GraphQLError> errors = ((GraphQLObjectMapperException) e).getErrors();
        Asserts.assertEquals(
            errors.get(0).getMessage(),
            "number of variable usages exceeds the limit: 1000"
        );
    }

    private String newVariableUsagesQuery(int listUsages) {
        return "{me(a: [" +
            String.join(",", Collections.nCopies(listUsages, "$v")) +
            "]){friends(b: $v){id}}}";
    }
}
