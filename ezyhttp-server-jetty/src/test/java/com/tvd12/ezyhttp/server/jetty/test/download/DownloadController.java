package com.tvd12.ezyhttp.server.jetty.test.download;

import com.tvd12.ezyfox.concurrent.callback.EzyResultCallback;
import com.tvd12.ezyfox.stream.EzyAnywayInputStreamLoader;
import com.tvd12.ezyfox.stream.EzyFileListInputStream;
import com.tvd12.ezyfox.util.EzyProcessor;
import com.tvd12.ezyhttp.core.constant.ContentTypes;
import com.tvd12.ezyhttp.core.constant.StatusCodes;
import com.tvd12.ezyhttp.server.core.annotation.Async;
import com.tvd12.ezyhttp.server.core.annotation.Controller;
import com.tvd12.ezyhttp.server.core.annotation.DoGet;
import com.tvd12.ezyhttp.server.core.handler.ResourceRequestHandler;
import com.tvd12.ezyhttp.server.core.request.RequestArguments;

import javax.servlet.AsyncContext;
import javax.servlet.http.HttpServletResponse;
import java.io.InputStream;
import java.util.Arrays;

@Controller("/download")
public class DownloadController {

    @Async
    @DoGet("/video")
    public void video(RequestArguments arguments) throws Exception {
        newVideoHandler(0).handle(arguments);
    }

    @Async
    @DoGet("/video-long-timeout")
    public void videoLongTimeout(RequestArguments arguments) throws Exception {
        newVideoHandler(30000).handle(arguments);
    }

    @Async
    @DoGet("/files")
    public void files(RequestArguments arguments) throws Exception {
        InputStream inputStream = new EzyFileListInputStream(
            Arrays.asList(DownloadState.firstPartFile, DownloadState.secondPartFile)
        );
        AsyncContext asyncContext = arguments.getAsyncContext();
        HttpServletResponse servletResponse = arguments.getResponse();
        servletResponse.setContentType(ContentTypes.TEXT_PLAIN);
        DownloadState.downloadManager.drainAsync(
            inputStream,
            servletResponse.getOutputStream(),
            new EzyResultCallback<Boolean>() {
                @Override
                public void onResponse(Boolean result) {
                    EzyProcessor.processWithException(inputStream::close);
                    asyncContext.complete();
                }

                @Override
                public void onException(Exception e) {
                    EzyProcessor.processWithException(inputStream::close);
                    servletResponse.setStatus(StatusCodes.INTERNAL_SERVER_ERROR);
                    asyncContext.complete();
                }
            }
        );
    }

    private static ResourceRequestHandler newVideoHandler(int defaultTimeout) {
        String path = DownloadState.videoFile.getAbsolutePath();
        return new ResourceRequestHandler(
            path,
            path,
            "mp4",
            new EzyAnywayInputStreamLoader(),
            DownloadState.downloadManager,
            defaultTimeout
        );
    }
}
