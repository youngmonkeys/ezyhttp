package com.tvd12.ezyhttp.server.graphql.scheme;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tvd12.ezyhttp.server.graphql.data.GraphQLError;
import com.tvd12.ezyhttp.server.graphql.data.GraphQLField;
import com.tvd12.ezyhttp.server.graphql.exception.GraphQLObjectMapperException;
import com.tvd12.ezyhttp.server.graphql.query.GraphQLQueryDefinition;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Map;

import static com.tvd12.ezyfox.io.EzyStrings.EMPTY_STRING;
import static com.tvd12.ezyfox.io.EzyStrings.isNotBlank;

public final class GraphQLSchemaParser {

    private final ObjectMapper objectMapper;
    private final int maxQueryLength;
    private final int maxQueryDepth;
    private final int maxQueryFields;
    private final int maxQueryDefinitions;

    public static final int DEFAULT_MAX_QUERY_LENGTH = 100_000;
    public static final int DEFAULT_MAX_QUERY_DEPTH = 20;
    public static final int DEFAULT_MAX_QUERY_FIELDS = 2_000;
    public static final int DEFAULT_MAX_QUERY_DEFINITIONS = 20;
    public static final int MAX_OPERATION_NAME_LENGTH = 256;
    public static final int MAX_VARIABLE_USAGES = 1_000;
    private static final String VARIABLE_PLACEHOLDER_FIELD =
        "__ezyhttp_graphql_variable__";

    public GraphQLSchemaParser(ObjectMapper objectMapper) {
        this(
            objectMapper,
            DEFAULT_MAX_QUERY_LENGTH,
            DEFAULT_MAX_QUERY_DEPTH,
            DEFAULT_MAX_QUERY_FIELDS
        );
    }

    public GraphQLSchemaParser(
        ObjectMapper objectMapper,
        int maxQueryLength,
        int maxQueryDepth,
        int maxQueryFields
    ) {
        this(
            objectMapper,
            maxQueryLength,
            maxQueryDepth,
            maxQueryFields,
            DEFAULT_MAX_QUERY_DEFINITIONS
        );
    }

    public GraphQLSchemaParser(
        ObjectMapper objectMapper,
        int maxQueryLength,
        int maxQueryDepth,
        int maxQueryFields,
        int maxQueryDefinitions
    ) {
        this.objectMapper = objectMapper;
        this.maxQueryLength = maxQueryLength > 0
            ? maxQueryLength
            : DEFAULT_MAX_QUERY_LENGTH;
        this.maxQueryDepth = maxQueryDepth > 0
            ? maxQueryDepth
            : DEFAULT_MAX_QUERY_DEPTH;
        this.maxQueryFields = maxQueryFields > 0
            ? maxQueryFields
            : DEFAULT_MAX_QUERY_FIELDS;
        this.maxQueryDefinitions = maxQueryDefinitions > 0
            ? maxQueryDefinitions
            : DEFAULT_MAX_QUERY_DEFINITIONS;
    }

    public GraphQLSchema parseQuery(
        String queryToParse,
        String operationName,
        Map<String, Object> variables
    ) {
        if (!isNotBlank(operationName)) {
            return parseQuery(queryToParse, variables);
        }
        validateQueryLength(queryToParse);
        validateOperationNameLength(operationName);
        String standardized = standardizeKeepOperationNames(queryToParse);
        String selectionSet = extractNamedOperation(standardized, operationName);
        if (selectionSet == null) {
            throw new GraphQLObjectMapperException(
                Collections.singletonList(
                    GraphQLError.builder()
                        .message("unknown operation named: " + operationName)
                        .build()
                )
            );
        }
        return parseQuery(selectionSet, variables);
    }

    @SuppressWarnings({"unchecked", "MethodLength"})
    public GraphQLSchema parseQuery(
        String queryToParse,
        Map<String, Object> variables
    ) {
        validateQueryLength(queryToParse);
        String query = standardize(queryToParse);

        Deque<GraphQLField.Builder> stack = new ArrayDeque<>();
        GraphQLSchema.Builder schemaBuilder = GraphQLSchema.builder();

        int queryLength = query.length();
        int nameLength = 0;
        int fieldCount = 0;
        int queryDefinitionCount = 0;
        int variableUsageCount = 0;
        char[] nameBuffer = new char[128];
        for (int i = 0; i < queryLength; ++i) {
            char ch = query.charAt(i);
            if (ch == '{') {
                if (stack.isEmpty()) {
                    GraphQLQueryDefinition.Builder queryBuilder =
                        GraphQLQueryDefinition.builder();
                    stack.push(queryBuilder);
                    continue;
                }

                GraphQLField.Builder builder = stack.peek();
                if (nameLength > 0) {
                    builder.name(String.copyValueOf(nameBuffer, 0, nameLength));
                    nameLength = 0;
                }
                if (stack.size() >= maxQueryDepth) {
                    throw newLimitExceededException(
                        "query depth exceeds the limit: " + maxQueryDepth
                    );
                }
                GraphQLField.Builder childBuilder = GraphQLField.builder();
                stack.push(childBuilder);
                continue;
            }

            if (ch == '(') {
                GraphQLField.Builder childBuilder = peekFieldStackItemOrThrow(
                    stack,
                    "there is no child"
                );
                StringBuilder argumentsBuilder = new StringBuilder();
                i = extractQueryArguments(
                    argumentsBuilder,
                    query,
                    i,
                    queryLength,
                    variables
                );
                String arguments = "{" + argumentsBuilder + "}";
                try {
                    Map<String, Object> argumentMap = objectMapper.readValue(
                        arguments,
                        Map.class
                    );
                    variableUsageCount = replaceVariablePlaceholders(
                        argumentMap,
                        variables,
                        variableUsageCount
                    );
                    childBuilder.arguments(argumentMap);
                } catch (GraphQLObjectMapperException e) {
                    throw e;
                } catch (Exception e) {
                    throw new GraphQLObjectMapperException(
                        Collections.singletonList(
                            GraphQLError.builder()
                                .message("invalid arguments: " + e.getMessage())
                                .build()
                        ),
                        e
                    );
                }
                continue;
            }

            if (ch == '}') {
                if (stack.isEmpty()) {
                    continue;
                }
                if (stack.size() == 1) {
                    GraphQLField.Builder item = stack.pop();
                    if (nameLength > 0) {
                        item.name(
                            String.copyValueOf(nameBuffer, 0, nameLength)
                        );
                        nameLength = 0;
                    }
                    queryDefinitionCount = addQueryDefinition(
                        schemaBuilder,
                        item,
                        queryDefinitionCount
                    );
                    continue;
                }

                GraphQLField.Builder childBuilder = stack.pop();
                if (nameLength > 0) {
                    childBuilder.name(
                        String.copyValueOf(nameBuffer, 0, nameLength)
                    );
                    nameLength = 0;
                }

                GraphQLField.Builder parentBuilder = peekFieldStackItemOrThrow(
                    stack,
                    "there is no parent case curly brace close"
                );
                fieldCount = increaseFieldCount(fieldCount);
                parentBuilder.addField(childBuilder.build());

                if (stack.size() == 1) {
                    GraphQLField.Builder item = stack.pop();
                    queryDefinitionCount = addQueryDefinition(
                        schemaBuilder,
                        item,
                        queryDefinitionCount
                    );
                }
            } else if (ch == ' ') { // ',' '\t' '\n' '+' have been removed
                if (stack.isEmpty()) {
                    GraphQLQueryDefinition.Builder queryBuilder =
                        GraphQLQueryDefinition.builder();
                    stack.push(queryBuilder);
                    nameLength = 0;
                    continue;
                }

                if (stack.size() == 1) {
                    GraphQLField.Builder item = stack.pop();
                    item.name(String.copyValueOf(nameBuffer, 0, nameLength));
                    nameLength = 0;
                    queryDefinitionCount = addQueryDefinition(
                        schemaBuilder,
                        item,
                        queryDefinitionCount
                    );

                    GraphQLQueryDefinition.Builder queryBuilder =
                        GraphQLQueryDefinition.builder();
                    stack.push(queryBuilder);
                    continue;
                }

                GraphQLField.Builder childBuilder = stack.pop();
                if (nameLength > 0) {
                    childBuilder.name(
                        String.copyValueOf(nameBuffer, 0, nameLength)
                    );
                    nameLength = 0;
                }

                GraphQLField.Builder parentBuilder = peekFieldStackItemOrThrow(
                    stack,
                    "there is no parent case space"
                );
                fieldCount = increaseFieldCount(fieldCount);
                parentBuilder.addField(childBuilder.build());

                GraphQLField.Builder newChildBuilder = GraphQLField.builder();
                stack.push(newChildBuilder);
            } else {
                if (nameLength == nameBuffer.length) {
                    nameBuffer = Arrays.copyOf(nameBuffer, nameLength * 2);
                }
                nameBuffer[nameLength++] = ch;
            }
        }
        return schemaBuilder.build();
    }

    private void validateQueryLength(String query) {
        if (query != null && query.length() > maxQueryLength) {
            throw newLimitExceededException(
                "query length exceeds the limit: " + maxQueryLength
            );
        }
    }

    private void validateOperationNameLength(String operationName) {
        if (operationName.length() > MAX_OPERATION_NAME_LENGTH) {
            throw newLimitExceededException(
                "operation name length exceeds the limit: " +
                    MAX_OPERATION_NAME_LENGTH
            );
        }
    }

    private int increaseFieldCount(int fieldCount) {
        int newFieldCount = fieldCount + 1;
        if (newFieldCount > maxQueryFields) {
            throw newLimitExceededException(
                "number of query fields exceeds the limit: " + maxQueryFields
            );
        }
        return newFieldCount;
    }

    private int addQueryDefinition(
        GraphQLSchema.Builder schemaBuilder,
        GraphQLField.Builder queryDefinitionBuilder,
        int queryDefinitionCount
    ) {
        int newQueryDefinitionCount = queryDefinitionCount + 1;
        if (newQueryDefinitionCount > maxQueryDefinitions) {
            throw newLimitExceededException(
                "number of queries exceeds the limit: " + maxQueryDefinitions
            );
        }
        schemaBuilder.addQueryDefinition(
            (GraphQLQueryDefinition) queryDefinitionBuilder.build()
        );
        return newQueryDefinitionCount;
    }

    private GraphQLObjectMapperException newLimitExceededException(
        String message
    ) {
        return new GraphQLObjectMapperException(
            Collections.singletonList(
                GraphQLError.builder()
                    .message(message)
                    .build()
            )
        );
    }

    private String extractNamedOperation(
        String standardizedQuery,
        String operationName
    ) {
        int queryLength = standardizedQuery.length();
        int[] nextOpenBraceIndexes = null;
        int[] closeBraceIndexes = null;
        int nameIdx = standardizedQuery.indexOf(operationName);
        while (nameIdx >= 0) {
            boolean validPrefix = nameIdx == 0
                || !isGraphQLNameChar(standardizedQuery.charAt(nameIdx - 1));
            int afterName = nameIdx + operationName.length();
            boolean validSuffix = afterName >= queryLength
                || !isGraphQLNameChar(standardizedQuery.charAt(afterName));
            if (validPrefix && validSuffix) {
                if (afterName >= queryLength) {
                    return null;
                }
                if (nextOpenBraceIndexes == null) {
                    nextOpenBraceIndexes = findNextOpenBraceIndexes(
                        standardizedQuery
                    );
                    closeBraceIndexes = findCloseBraceIndexes(
                        standardizedQuery
                    );
                }
                int braceStart = nextOpenBraceIndexes[afterName];
                if (braceStart < 0) {
                    return null;
                }
                int braceEnd = closeBraceIndexes[braceStart];
                if (braceEnd >= 0) {
                    return standardizedQuery.substring(braceStart, braceEnd + 1);
                }
            }
            nameIdx = standardizedQuery.indexOf(operationName, nameIdx + 1);
        }
        return null;
    }

    private int[] findNextOpenBraceIndexes(String query) {
        int queryLength = query.length();
        int[] answer = new int[queryLength];
        int nextOpenBraceIndex = -1;
        for (int i = queryLength - 1; i >= 0; --i) {
            if (query.charAt(i) == '{') {
                nextOpenBraceIndex = i;
            }
            answer[i] = nextOpenBraceIndex;
        }
        return answer;
    }

    private int[] findCloseBraceIndexes(String query) {
        int queryLength = query.length();
        int[] answer = new int[queryLength];
        Arrays.fill(answer, -1);
        int[] openBraceStack = new int[queryLength];
        int stackSize = 0;
        for (int i = 0; i < queryLength; ++i) {
            char ch = query.charAt(i);
            if (ch == '{') {
                openBraceStack[stackSize++] = i;
            } else if (ch == '}') {
                if (stackSize > 0) {
                    answer[openBraceStack[--stackSize]] = i;
                }
            }
        }
        return answer;
    }

    /**
     * Remove redundant '\t', '\n', '+', ',', ' ' in query.
     *
     * @param query query in original format
     * @return standardized query
     */
    private String standardize(String query) {
        if (query == null) {
            return EMPTY_STRING;
        }
        String trimmedQuery = query.trim();
        StringBuilder forwardStandard = forwardStandardize(trimmedQuery);
        String backwardStandard = backwardStandardize(
            forwardStandard.toString()
        );
        return removeQueryPrefix(backwardStandard);
    }

    private String standardizeKeepOperationNames(String query) {
        if (query == null) {
            return EMPTY_STRING;
        }
        StringBuilder forwardStandard = forwardStandardize(query.trim());
        return backwardStandardize(forwardStandard.toString());
    }

    private StringBuilder forwardStandardize(String query) {
        int queryLength = query.length();
        StringBuilder answer = new StringBuilder();
        for (int i = 0; i < queryLength; ++i) {
            char ch = query.charAt(i);
            if (ch == '(') {
                StringBuilder argumentsBuilder = new StringBuilder();
                i = extractQueryArguments(
                    argumentsBuilder,
                    query,
                    i,
                    queryLength,
                    null
                );
                answer
                    .append('(')
                    .append(argumentsBuilder)
                    .append(')');
                continue;
            }
            if (ch == '{' || ch == '}') {
                answer.append(ch);
            } else if (ch == '+' || ch == ',' || ch == ' ' || ch == '\t' || ch == '\n') {
                if (answer.length() == 0) {
                    continue;
                }
                char lastChar = answer.charAt(answer.length() - 1);
                if ((lastChar != ' ') && (lastChar != '{')) {
                    answer.append(' ');
                }
            } else {
                answer.append(ch);
            }
        }
        return answer;
    }

    private String backwardStandardize(String query) {
        int queryLength = query.length();
        char[] answer = new char[queryLength];
        int start = queryLength;
        for (int i = queryLength - 1; i >= 0; --i) {
            char ch = query.charAt(i);
            if (ch == ' ') { // ',' '\t' '\n' '+' have been removed in forward pass
                if (start == queryLength) {
                    continue;
                }
                char firstChar = answer[start];
                if ((firstChar != '{') && (firstChar != '}')) {
                    answer[--start] = ' ';
                }
            } else {
                answer[--start] = ch;
            }
        }
        return new String(answer, start, queryLength - start);
    }

    private String removeQueryPrefix(String s) {
        String prefix = "query";
        if (s.startsWith(prefix)
            && (s.length() == prefix.length()
            || !isGraphQLNameChar(s.charAt(prefix.length())))
        ) {
            int selectionStart = findOperationSelectionStart(
                s,
                prefix.length()
            );
            return selectionStart >= 0
                ? s.substring(selectionStart)
                : s.substring(prefix.length());
        }
        return s;
    }

    private int findOperationSelectionStart(String s, int start) {
        int parenthesesCount = 0;
        int quoteCount = 0;
        int quotesCount = 0;
        int length = s.length();
        for (int i = start; i < length; ++i) {
            char prevCh = i > 0 ? s.charAt(i - 1) : 0;
            char ch = s.charAt(i);
            if (prevCh != '\\' && ch == '\'') {
                quoteCount = quoteCount == 0 ? 1 : 0;
            } else if (prevCh != '\\' && ch == '"') {
                quotesCount = quotesCount == 0 ? 1 : 0;
            } else if (quoteCount == 0 && quotesCount == 0) {
                if (ch == '(') {
                    ++parenthesesCount;
                } else if (ch == ')') {
                    --parenthesesCount;
                } else if (ch == '{' && parenthesesCount == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    private int extractQueryArguments(
        StringBuilder argumentsBuilder,
        String query,
        int start,
        int queryLength,
        Map<String, Object> variables
    ) {
        int i = start + 1;
        int quoteCount = 0;
        int quotesCount = 0;
        for (; i < queryLength; ++i) {
            char prevCh = query.charAt(i - 1);
            char ch = query.charAt(i);
            if (prevCh != '\\' && ch == '\'') {
                quoteCount = quoteCount == 0 ? 1 : 0;
            } else if (prevCh != '\\' && ch == '"') {
                quotesCount = quotesCount == 0 ? 1 : 0;
            } else if (ch == ')' && quoteCount == 0 && quotesCount == 0) {
                break;
            } else if (variables != null && ch == '$') {
                StringBuilder varNameBuilder = new StringBuilder();
                for (++i; i < queryLength; ++i) {
                    ch = query.charAt(i);
                    if (isGraphQLNameChar(ch)) {
                        varNameBuilder.append(ch);
                    } else {
                        --i;
                        break;
                    }
                }
                argumentsBuilder
                    .append("{\"")
                    .append(VARIABLE_PLACEHOLDER_FIELD)
                    .append("\":\"")
                    .append(varNameBuilder)
                    .append("\"}");
                continue;
            }
            argumentsBuilder.append(ch);
        }
        return i;
    }

    @SuppressWarnings("unchecked")
    private int replaceVariablePlaceholders(
        Map<String, Object> arguments,
        Map<String, Object> variables,
        int currentVariableUsageCount
    ) {
        int variableUsageCount = currentVariableUsageCount;
        if (arguments == null || variables == null) {
            return variableUsageCount;
        }
        Deque<Object> stack = new ArrayDeque<>();
        stack.push(arguments);
        while (!stack.isEmpty()) {
            Object item = stack.pop();
            if (item instanceof Map) {
                Map<String, Object> map = (Map<String, Object>) item;
                for (Map.Entry<String, Object> entry : map.entrySet()) {
                    Object value = entry.getValue();
                    if (isVariablePlaceholder(value)) {
                        variableUsageCount = increaseVariableUsageCount(
                            variableUsageCount
                        );
                        entry.setValue(getVariableValue(value, variables));
                    } else if (value instanceof Map || value instanceof List) {
                        stack.push(value);
                    }
                }
            } else {
                List<Object> list = (List<Object>) item;
                int size = list.size();
                for (int i = 0; i < size; ++i) {
                    Object value = list.get(i);
                    if (isVariablePlaceholder(value)) {
                        variableUsageCount = increaseVariableUsageCount(
                            variableUsageCount
                        );
                        list.set(i, getVariableValue(value, variables));
                    } else if (value instanceof Map || value instanceof List) {
                        stack.push(value);
                    }
                }
            }
        }
        return variableUsageCount;
    }

    private int increaseVariableUsageCount(int variableUsageCount) {
        int newVariableUsageCount = variableUsageCount + 1;
        if (newVariableUsageCount > MAX_VARIABLE_USAGES) {
            throw newLimitExceededException(
                "number of variable usages exceeds the limit: " +
                    MAX_VARIABLE_USAGES
            );
        }
        return newVariableUsageCount;
    }

    private boolean isVariablePlaceholder(Object value) {
        return value instanceof Map
            && ((Map<?, ?>) value).size() == 1
            && ((Map<?, ?>) value).containsKey(VARIABLE_PLACEHOLDER_FIELD);
    }

    private Object getVariableValue(
        Object placeholder,
        Map<String, Object> variables
    ) {
        Object variableName = ((Map<?, ?>) placeholder).get(
            VARIABLE_PLACEHOLDER_FIELD
        );
        return variableName instanceof String
            ? variables.get(variableName)
            : null;
    }

    private boolean isGraphQLNameChar(char ch) {
        return (ch >= 'A' && ch <= 'Z')
            || (ch >= 'a' && ch <= 'z')
            || (ch >= '0' && ch <= '9')
            || ch == '_';
    }

    private GraphQLField.Builder peekFieldStackItemOrThrow(
        Deque<GraphQLField.Builder> stack,
        String message
    ) {
        GraphQLField.Builder parentBuilder = stack.peek();
        if (parentBuilder == null) {
            throw new GraphQLObjectMapperException(
                Collections.singletonList(
                    GraphQLError.builder()
                        .message(message)
                        .build()
                )
            );
        }
        return parentBuilder;
    }
}
