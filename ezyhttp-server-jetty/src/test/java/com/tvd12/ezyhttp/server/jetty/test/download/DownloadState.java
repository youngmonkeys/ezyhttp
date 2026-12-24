package com.tvd12.ezyhttp.server.jetty.test.download;

import com.tvd12.ezyhttp.server.core.resources.ServletResourceDownloadManager;

import java.io.File;

public final class DownloadState {

    public static volatile File videoFile;
    public static volatile File firstPartFile;
    public static volatile File secondPartFile;
    public static volatile ServletResourceDownloadManager downloadManager;

    private DownloadState() {}
}
