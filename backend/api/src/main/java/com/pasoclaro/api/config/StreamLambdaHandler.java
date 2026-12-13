package com.pasoclaro.api.config;

import com.amazonaws.serverless.exceptions.ContainerInitializationException;
import com.amazonaws.serverless.proxy.model.AwsProxyResponse;
import com.amazonaws.serverless.proxy.model.HttpApiV2ProxyRequest;
import com.amazonaws.serverless.proxy.spring.SpringBootLambdaContainerHandler;
import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestStreamHandler;
import com.pasoclaro.api.Application;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

public class StreamLambdaHandler implements RequestStreamHandler {
    private final SpringBootLambdaContainerHandler<HttpApiV2ProxyRequest, AwsProxyResponse> handler;
    public StreamLambdaHandler() { this(Holder.HANDLER); }
    StreamLambdaHandler(SpringBootLambdaContainerHandler<HttpApiV2ProxyRequest, AwsProxyResponse> handler) {
        this.handler = handler;
    }
    static SpringBootLambdaContainerHandler<HttpApiV2ProxyRequest, AwsProxyResponse> create(String... profiles) {
        try {
            var handler = SpringBootLambdaContainerHandler.getHttpApiV2ProxyHandler(Application.class, profiles);
            handler.getContainerConfig().addBinaryContentTypes("application/pdf");
            return handler;
        } catch (ContainerInitializationException e) { throw new IllegalStateException("No se pudo iniciar la API Lambda", e); }
    }
    private static final class Holder {
        private static final SpringBootLambdaContainerHandler<HttpApiV2ProxyRequest, AwsProxyResponse> HANDLER = create("lambda");
    }
    @Override public void handleRequest(InputStream input, OutputStream output, Context context) throws IOException {
        handler.proxyStream(input, output, context);
    }
}
