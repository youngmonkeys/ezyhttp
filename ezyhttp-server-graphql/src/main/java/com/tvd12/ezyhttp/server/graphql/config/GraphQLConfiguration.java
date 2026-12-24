package com.tvd12.ezyhttp.server.graphql.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tvd12.ezyfox.annotation.EzyProperty;
import com.tvd12.ezyfox.bean.EzyBeanConfig;
import com.tvd12.ezyfox.bean.EzySingletonFactory;
import com.tvd12.ezyfox.bean.EzySingletonFactoryAware;
import com.tvd12.ezyfox.bean.annotation.EzyConfigurationAfter;
import com.tvd12.ezyhttp.server.graphql.controller.GraphQLController;
import com.tvd12.ezyhttp.server.graphql.data.GraphQLDataFilter;
import com.tvd12.ezyhttp.server.graphql.fetcher.GraphQLDataFetcher;
import com.tvd12.ezyhttp.server.graphql.fetcher.GraphQLDataFetcherManager;
import com.tvd12.ezyhttp.server.graphql.fetcher.GraphQLDataFetcherProvider;
import com.tvd12.ezyhttp.server.graphql.interceptor.GraphQLInterceptorManager;
import com.tvd12.ezyhttp.server.graphql.json.GraphQLObjectMapperFactory;
import com.tvd12.ezyhttp.server.graphql.scheme.GraphQLSchemaParser;
import lombok.Setter;

import java.util.List;

@Setter
@EzyConfigurationAfter
public class GraphQLConfiguration implements 
        EzyBeanConfig,
        EzySingletonFactoryAware {

    @EzyProperty("graphql.enable")
    private boolean graphQLEnable;

    @EzyProperty("graphql.authenticated")
    private boolean graphQLAuthenticated;

    @EzyProperty("graphql.max_query_length")
    private int graphQLMaxQueryLength =
        GraphQLSchemaParser.DEFAULT_MAX_QUERY_LENGTH;

    @EzyProperty("graphql.max_query_depth")
    private int graphQLMaxQueryDepth =
        GraphQLSchemaParser.DEFAULT_MAX_QUERY_DEPTH;

    @EzyProperty("graphql.max_query_fields")
    private int graphQLMaxQueryFields =
        GraphQLSchemaParser.DEFAULT_MAX_QUERY_FIELDS;

    @EzyProperty("graphql.max_query_definitions")
    private int graphQLMaxQueryDefinitions =
        GraphQLSchemaParser.DEFAULT_MAX_QUERY_DEFINITIONS;

    private EzySingletonFactory singletonFactory;

    @SuppressWarnings("unchecked")
    @Override
    public void config() {
        if (!graphQLEnable) {
            return;
        }
        GraphQLObjectMapperFactory graphQLObjectMapperFactory =
            new GraphQLObjectMapperFactory();
        ObjectMapper objectMapper = graphQLObjectMapperFactory
            .newObjectMapper();
        GraphQLSchemaParser schemaParser = new GraphQLSchemaParser(
            objectMapper,
            graphQLMaxQueryLength,
            graphQLMaxQueryDepth,
            graphQLMaxQueryFields,
            graphQLMaxQueryDefinitions
        );
        GraphQLDataFilter dataFilter = new GraphQLDataFilter();
        GraphQLDataFetcherManager.Builder dataFetcherManagerBuilder =
            GraphQLDataFetcherManager.builder();
        List<GraphQLDataFetcher> dataFetchers = singletonFactory
            .getSingletonsOf(GraphQLDataFetcher.class);
        for (GraphQLDataFetcher dataFetcher : dataFetchers) {
            dataFetcherManagerBuilder.addDataFetcher(dataFetcher);
        }
        List<GraphQLDataFetcherProvider> dataFetcherProviders = singletonFactory
            .getSingletonsOf(GraphQLDataFetcherProvider.class);
        GraphQLDataFetcherManager dataFetcherManager = dataFetcherManagerBuilder
            .dataFetcherProviders(dataFetcherProviders)
            .build();
        GraphQLInterceptorManager interceptorManager =
            new GraphQLInterceptorManager(singletonFactory);
        GraphQLController controller = GraphQLController.builder()
            .authenticated(graphQLAuthenticated)
            .objectMapper(objectMapper)
            .schemaParser(schemaParser)
            .dataFilter(dataFilter)
            .dataFetcherManager(dataFetcherManager)
            .interceptorManager(interceptorManager)
            .build();
        singletonFactory.addSingleton(dataFetcherManager);
        singletonFactory.addSingleton(controller);
    }
}
