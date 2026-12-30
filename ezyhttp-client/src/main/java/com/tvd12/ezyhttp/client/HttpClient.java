package com.tvd12.ezyhttp.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tvd12.ezyfox.builder.EzyBuilder;
import com.tvd12.ezyfox.io.EzyStrings;
import com.tvd12.ezyfox.util.EzyFileUtil;
import com.tvd12.ezyfox.util.EzyLoggable;
import com.tvd12.ezyhttp.client.concurrent.DownloadCancellationToken;
import com.tvd12.ezyhttp.client.concurrent.UploadCancellationToken;
import com.tvd12.ezyhttp.client.data.DownloadFileResult;
import com.tvd12.ezyhttp.client.exception.DownloadCancelledException;
import com.tvd12.ezyhttp.client.exception.UploadCancelledException;
import com.tvd12.ezyhttp.client.request.DownloadRequest;
import com.tvd12.ezyhttp.client.request.Request;
import com.tvd12.ezyhttp.client.request.RequestEntity;
import com.tvd12.ezyhttp.client.request.UploadRequest;
import com.tvd12.ezyhttp.core.codec.BodyDeserializer;
import com.tvd12.ezyhttp.core.codec.BodySerializer;
import com.tvd12.ezyhttp.core.codec.DataConverters;
import com.tvd12.ezyhttp.core.constant.ContentEncoding;
import com.tvd12.ezyhttp.core.constant.ContentTypes;
import com.tvd12.ezyhttp.core.constant.Headers;
import com.tvd12.ezyhttp.core.constant.HttpMethod;
import com.tvd12.ezyhttp.core.constant.StatusCodes;
import com.tvd12.ezyhttp.core.data.MultiValueMap;
import com.tvd12.ezyhttp.core.exception.HttpBadRequestException;
import com.tvd12.ezyhttp.core.exception.HttpConflictException;
import com.tvd12.ezyhttp.core.exception.HttpForbiddenException;
import com.tvd12.ezyhttp.core.exception.HttpInternalServerErrorException;
import com.tvd12.ezyhttp.core.exception.HttpMethodNotAllowedException;
import com.tvd12.ezyhttp.core.exception.HttpNotAcceptableException;
import com.tvd12.ezyhttp.core.exception.HttpNotFoundException;
import com.tvd12.ezyhttp.core.exception.HttpPaymentRequiredException;
import com.tvd12.ezyhttp.core.exception.HttpRequestException;
import com.tvd12.ezyhttp.core.exception.HttpRequestTimeoutException;
import com.tvd12.ezyhttp.core.exception.HttpTooManyRequestsException;
import com.tvd12.ezyhttp.core.exception.HttpUnauthorizedException;
import com.tvd12.ezyhttp.core.exception.HttpUnsupportedMediaTypeException;
import com.tvd12.ezyhttp.core.json.ObjectMapperBuilder;
import com.tvd12.ezyhttp.core.response.ResponseEntity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.zip.GZIPInputStream;

import static com.tvd12.ezyfox.io.EzyStrings.isBlank;
import static com.tvd12.ezyfox.util.EzyFileUtil.getFileExtension;
import static com.tvd12.ezyhttp.client.concurrent.DownloadCancellationToken.ALWAYS_RUN;
import static com.tvd12.ezyhttp.core.constant.Headers.ACCEPT_ENCODING;
import static com.tvd12.ezyhttp.core.constant.Headers.CONTENT_ENCODING;
import static com.tvd12.ezyhttp.core.constant.Headers.USER_AGENT;

@SuppressWarnings("MethodCount")
public class HttpClient extends EzyLoggable {

    protected final int defaultReadTimeout;
    protected final int defaultConnectTimeout;
    protected final DataConverters dataConverters;
    protected final String defaultUserAgent;
    protected final boolean followRedirects;

    public static final int NO_TIMEOUT = -1;
    private static final String FALLBACK_VERSION = "1.5.8";
    private static final int UPLOAD_BUFFER_SIZE = 8 * 1024;

    protected HttpClient(Builder builder) {
        this.defaultReadTimeout = builder.readTimeout;
        this.defaultConnectTimeout = builder.connectTimeout;
        this.dataConverters = builder.dataConverters;
        this.defaultUserAgent = builder.userAgent != null
            ? builder.userAgent
            : autoUserAgent(HttpClient.class.getPackage());
        this.followRedirects = builder.followRedirects;
    }

    private static String autoUserAgent(Package pkg) {
        String version;
        try {
            version = pkg != null
                ? pkg.getImplementationVersion()
                : null;
        } catch (Throwable e) {
            version = null;
        }
        return "EzyHttp-Client/" +
            (version != null ? version : FALLBACK_VERSION);
    }

    public <T> T call(Request request) throws Exception {
        ResponseEntity response = request(
            request.getMethod(),
            request.getURL(),
            request.getEntity(),
            request.getResponseTypes(),
            request.getConnectTimeout(),
            request.getReadTimeout()
        );
        return getResponseBody(response);
    }

    public ResponseEntity request(Request request) throws Exception {
        return request(
            request.getMethod(),
            request.getURL(),
            request.getEntity(),
            request.getResponseTypes(),
            request.getConnectTimeout(),
            request.getReadTimeout()
        );
    }

    @SuppressWarnings("MethodLength")
    public ResponseEntity request(
        HttpMethod method,
        String url,
        RequestEntity entity,
        Map<Integer, Class<?>> responseTypes,
        int connectTimeout,
        int readTimeout
    ) throws Exception {
        if (url == null) {
            throw new IllegalArgumentException("url can not be null");
        }
        logger.debug(
            "start: {} - {} - {}",
            method, url,
            entity != null ? entity.getHeaders() : null
        );
        HttpURLConnection connection = connect(url);
        try {
            connection.setConnectTimeout(
                connectTimeout > 0 ? connectTimeout : defaultConnectTimeout
            );
            connection.setReadTimeout(
                readTimeout > 0 ? readTimeout : defaultReadTimeout
            );
            connection.setRequestMethod(method.toString());
            connection.setDoInput(true);
            connection.setDoOutput(method.hasOutput());
            connection.setInstanceFollowRedirects(
                followRedirects && method == HttpMethod.GET
            );
            MultiValueMap requestHeaders = entity != null ? entity.getHeaders() : null;
            if (requestHeaders != null) {
                Map<String, String> encodedHeaders = requestHeaders.toMap();
                for (Entry<String, String> requestHeader : encodedHeaders.entrySet()) {
                    connection.setRequestProperty(
                        requestHeader.getKey(),
                        requestHeader.getValue()
                    );
                }
            }
            if (connection.getRequestProperty(ACCEPT_ENCODING) == null) {
                connection.setRequestProperty(
                    ACCEPT_ENCODING,
                    ContentEncoding.GZIP.getValue()
                );
            }
            if (connection.getRequestProperty(USER_AGENT) == null) {
                connection.setRequestProperty(USER_AGENT, defaultUserAgent);
            }
            Object requestBody = null;
            if (method != HttpMethod.GET && entity != null) {
                requestBody = entity.getBody();
            }
            byte[] requestBodyBytes = null;
            if (requestBody != null) {
                String requestContentType = connection.getRequestProperty(Headers.CONTENT_TYPE);
                if (requestContentType == null) {
                    requestContentType = ContentTypes.APPLICATION_JSON;
                    connection.setRequestProperty(
                        Headers.CONTENT_TYPE,
                        ContentTypes.APPLICATION_JSON
                    );
                }
                requestBodyBytes = serializeRequestBody(requestContentType, requestBody);
                int requestContentLength = requestBodyBytes.length;
                connection.setFixedLengthStreamingMode(requestContentLength);
            }

            connection.connect();

            if (requestBodyBytes != null) {
                if (method.hasOutput()) {
                    OutputStream outputStream = connection.getOutputStream();
                    outputStream.write(requestBodyBytes);
                    outputStream.flush();
                    outputStream.close();
                } else {
                    throw new IllegalArgumentException(
                        method + " method can not have a payload body"
                    );
                }
            }
            ResponseEntity response = processConnectionResponse(connection, responseTypes);
            logger.debug(
                "end: {} - {} - {} - {}",
                method,
                url,
                response.getStatus(),
                response.getHeaders()
            );
            return response;
        } finally {
            connection.disconnect();
        }
    }

    public HttpURLConnection connect(String url) throws Exception {
        URL requestURL = new URL(url);
        return (HttpURLConnection) requestURL.openConnection();
    }

    protected byte[] serializeRequestBody(
        String contentType,
        Object requestBody
    ) throws IOException {
        BodySerializer serializer = dataConverters.getBodySerializer(contentType);
        return serializer.serialize(requestBody);
    }

    protected ResponseEntity processConnectionResponse(
        HttpURLConnection connection,
        Map<Integer, Class<?>> responseTypes
    ) throws Exception {
        int responseCode = connection.getResponseCode();
        Map<String, List<String>> headerFields = connection.getHeaderFields();
        MultiValueMap responseHeaders = MultiValueMap.of(headerFields);
        String responseContentType = responseHeaders.getValue(Headers.CONTENT_TYPE);
        if (responseContentType == null) {
            responseContentType = ContentTypes.APPLICATION_JSON;
        }
        InputStream inputStream = HttpMethod.HEAD.equalsValue(
            connection.getRequestMethod()
        )
            ? null
            : decorateInputStream(
                connection,
                responseCode >= 400
                    ? connection.getErrorStream()
                    : connection.getInputStream()
            );
        Object responseBody = null;
        if (inputStream != null) {
            try {
                int responseContentLength = connection.getContentLength();
                Class<?> responseType = responseTypes.get(responseCode);
                responseBody = deserializeResponseBody(
                    responseContentType,
                    responseContentLength,
                    inputStream,
                    responseType
                );
            } finally {
                inputStream.close();
            }
        }
        return new ResponseEntity(responseCode, responseHeaders, responseBody);
    }

    protected Object deserializeResponseBody(
        String contentType,
        int contentLength,
        InputStream inputStream,
        Class<?> responseType
    ) throws IOException {
        BodyDeserializer deserializer = dataConverters.getBodyDeserializer(contentType);
        Object body;
        if (responseType != null) {
            if (responseType == String.class) {
                body = deserializer.deserializeToString(inputStream, contentLength);
            } else {
                body = deserializer.deserialize(inputStream, responseType);
            }
        } else {
            body = deserializer.deserializeToString(inputStream, contentLength);
            if (body != null) {
                try {
                    body = deserializer.deserialize((String) body, Map.class);
                } catch (Exception e) {
                    // do nothing
                }
            }
        }
        return body;
    }

    @SuppressWarnings("unchecked")
    public <T> T getResponseBody(ResponseEntity entity) throws Exception {
        int statusCode = entity.getStatus();
        Object body = entity.getBody();
        if (statusCode < 400) {
            return (T) body;
        }
        throw translateErrorCode(statusCode, body);
    }

    private Exception translateErrorCode(int statusCode, Object body) {
        if (statusCode == StatusCodes.BAD_REQUEST) {
            return new HttpBadRequestException(body);
        }
        if (statusCode == StatusCodes.NOT_FOUND) {
            return new HttpNotFoundException(body);
        }
        if (statusCode == StatusCodes.UNAUTHORIZED) {
            return new HttpUnauthorizedException(body);
        }
        if (statusCode == StatusCodes.PAYMENT_REQUIRED) {
            return new HttpPaymentRequiredException(body);
        }
        if (statusCode == StatusCodes.FORBIDDEN) {
            return new HttpForbiddenException(body);
        }
        if (statusCode == StatusCodes.METHOD_NOT_ALLOWED) {
            return new HttpMethodNotAllowedException(body);
        }
        if (statusCode == StatusCodes.NOT_ACCEPTABLE) {
            return new HttpNotAcceptableException(body);
        }
        if (statusCode == StatusCodes.REQUEST_TIMEOUT) {
            return new HttpRequestTimeoutException(body);
        }
        if (statusCode == StatusCodes.CONFLICT) {
            return new HttpConflictException(body);
        }
        if (statusCode == StatusCodes.UNSUPPORTED_MEDIA_TYPE) {
            return new HttpUnsupportedMediaTypeException(body);
        }
        if (statusCode == StatusCodes.TOO_MANY_REQUESTS) {
            return new HttpTooManyRequestsException(body);
        }
        if (statusCode == StatusCodes.INTERNAL_SERVER_ERROR) {
            return new HttpInternalServerErrorException(body);
        }
        return new HttpRequestException(statusCode, body);
    }

    /**
     * Downloads a file from a URL and store to a file.
     *
     * @param fileURL       HTTP URL of the file to be downloaded
     * @param storeLocation path of the directory to save the file
     * @return the downloaded file name
     * @throws IOException when there is any I/O error
     */
    public String download(
        String fileURL,
        File storeLocation
    ) throws Exception {
        return download(fileURL, storeLocation, ALWAYS_RUN);
    }

    /**
     * Downloads a file from a URL and store to a file.
     *
     * @param fileURL           HTTP URL of the file to be downloaded
     * @param storeLocation     path of the directory to save the file
     * @param cancellationToken the token to cancel
     * @return the downloaded file name
     * @throws IOException when there is any I/O error
     */
    public String download(
        String fileURL,
        File storeLocation,
        DownloadCancellationToken cancellationToken
    ) throws Exception {
        return download(
            new DownloadRequest(fileURL),
            storeLocation,
            cancellationToken
        );
    }

    /**
     * Downloads a file from a URL and store to a file.
     *
     * @param request       the request of the file to be downloaded
     * @param storeLocation path of the directory to save the file
     * @return the downloaded file name
     * @throws IOException when there is any I/O error
     */
    public String download(
        DownloadRequest request,
        File storeLocation
    ) throws Exception {
        return download(request, storeLocation, ALWAYS_RUN);
    }

    /**
     * Downloads a file from a URL and store to a file.
     *
     * @param request           the request of the file to be downloaded
     * @param storeLocation     path of the directory to save the file
     * @param cancellationToken the token to cancel
     * @return the downloaded file name
     * @throws IOException when there is any I/O error
     */
    public String download(
        DownloadRequest request,
        File storeLocation,
        DownloadCancellationToken cancellationToken
    ) throws Exception {
        String fileURL = request.getFileURL();
        HttpURLConnection connection = connect(fileURL);
        try {
            decorateDownloadConnection(connection, request);
            connection.connect();
            return download(connection, fileURL, storeLocation, cancellationToken);
        } finally {
            connection.disconnect();
        }
    }

    private String download(
        HttpURLConnection connection,
        String fileURL,
        File storeLocation,
        DownloadCancellationToken cancellationToken
    ) throws Exception {
        int responseCode = connection.getResponseCode();
        if (responseCode >= 400) {
            throw processDownloadError(connection, fileURL, responseCode);
        }
        checkDownloadRedirect(connection, fileURL, responseCode);
        String disposition = connection.getHeaderField("Content-Disposition");
        String fileName = getDownloadFileName(fileURL, disposition);
        Files.createDirectories(storeLocation.toPath());
        File storeFile = Paths.get(storeLocation.toString(), fileName).toFile();
        File downloadingFile = new File(storeFile + ".downloading");
        Path downloadingFilePath = downloadingFile.toPath();
        Files.deleteIfExists(downloadingFilePath);
        Files.createFile(downloadingFilePath);

        try (
            InputStream inputStream = decorateInputStream(
                connection,
                connection.getInputStream()
            )
        ) {
            try (FileOutputStream outputStream = new FileOutputStream(downloadingFile)) {
                int bytesRead;
                byte[] buffer = new byte[1024];
                while ((bytesRead = inputStream.read(buffer)) != -1) {
                    if (cancellationToken.isCancelled()) {
                        break;
                    }
                    outputStream.write(buffer, 0, bytesRead);
                }
            }
        }
        if (cancellationToken.isCancelled()) {
            Files.deleteIfExists(downloadingFilePath);
            throw new DownloadCancelledException(fileURL);
        }
        Files.move(
            downloadingFile.toPath(),
            storeFile.toPath(),
            StandardCopyOption.REPLACE_EXISTING
        );
        return fileName;
    }

    /**
     * Downloads a file from a URL and store to an output stream.
     *
     * @param fileURL      HTTP URL of the file to be downloaded
     * @param outputStream the output stream to save the file
     * @throws IOException when there is any I/O error
     */
    public void download(
        String fileURL,
        OutputStream outputStream
    ) throws Exception {
        download(fileURL, outputStream, ALWAYS_RUN);
    }

    /**
     * Downloads a file from a URL and store to an output stream.
     *
     * @param fileURL           HTTP URL of the file to be downloaded
     * @param outputStream      the output stream to save the file
     * @param cancellationToken the token to cancel
     * @throws IOException when there is any I/O error
     */
    public void download(
        String fileURL,
        OutputStream outputStream,
        DownloadCancellationToken cancellationToken
    ) throws Exception {
        download(new DownloadRequest(fileURL), outputStream, cancellationToken);
    }

    /**
     * Downloads a file from a URL and store to an output stream.
     *
     * @param request      the request of the file to be downloaded
     * @param outputStream the output stream to save the file
     * @throws IOException when there is any I/O error
     */
    public void download(
        DownloadRequest request,
        OutputStream outputStream
    ) throws Exception {
        download(request, outputStream, ALWAYS_RUN);
    }

    /**
     * Downloads a file from a URL and store to an output stream.
     *
     * @param request           the request of the file to be downloaded
     * @param outputStream      the output stream to save the file
     * @param cancellationToken the token to cancel
     * @throws IOException when there is any I/O error
     */
    public void download(
        DownloadRequest request,
        OutputStream outputStream,
        DownloadCancellationToken cancellationToken
    ) throws Exception {
        String fileURL = request.getFileURL();
        HttpURLConnection connection = connect(fileURL);
        try {
            decorateDownloadConnection(connection, request);
            connection.connect();
            download(connection, fileURL, outputStream, cancellationToken);
        } finally {
            connection.disconnect();
        }
    }

    private void download(
        HttpURLConnection connection,
        String fileURL,
        OutputStream outputStream,
        DownloadCancellationToken cancellationToken
    ) throws Exception {
        int responseCode = connection.getResponseCode();
        if (responseCode >= 400) {
            throw processDownloadError(connection, fileURL, responseCode);
        }
        checkDownloadRedirect(connection, fileURL, responseCode);
        try (
            InputStream inputStream = decorateInputStream(
                connection,
                connection.getInputStream()
            )
        ) {
            int bytesRead;
            byte[] buffer = new byte[1024];
            while ((bytesRead = inputStream.read(buffer)) != -1) {
                if (cancellationToken.isCancelled()) {
                    break;
                }
                outputStream.write(buffer, 0, bytesRead);
            }
        }
        if (cancellationToken.isCancelled()) {
            throw new DownloadCancelledException(fileURL);
        }
    }

    public DownloadFileResult download(
        String fileUrl,
        File storeLocation,
        String fileName
    ) throws Exception {
        return download(
            fileUrl,
            storeLocation,
            fileName,
            ALWAYS_RUN
        );
    }

    public DownloadFileResult download(
        String fileUrl,
        File storeLocation,
        String fileName,
        DownloadCancellationToken cancellationToken
    ) throws Exception {
        return download(
            new DownloadRequest(fileUrl),
            storeLocation,
            fileName,
            cancellationToken
        );
    }

    public DownloadFileResult download(
        DownloadRequest request,
        File storeLocation,
        String fileName
    ) throws Exception {
        return download(
            request,
            storeLocation,
            fileName,
            DownloadCancellationToken.ALWAYS_RUN
        );
    }

    public DownloadFileResult download(
        DownloadRequest request,
        File storeLocation,
        String fileName,
        DownloadCancellationToken cancellationToken
    ) throws Exception {
        String fileURL = request.getFileURL();
        HttpURLConnection connection = connect(fileURL);
        try {
            decorateDownloadConnection(connection, request);
            connection.connect();
            return download(
                connection,
                request,
                storeLocation,
                fileName,
                cancellationToken
            );
        } finally {
            connection.disconnect();
        }
    }

    @SuppressWarnings("MethodLength")
    private DownloadFileResult download(
        HttpURLConnection originalConnection,
        DownloadRequest request,
        File storeLocation,
        String fileName,
        DownloadCancellationToken cancellationToken
    ) throws Exception {
        HttpURLConnection connection = originalConnection;
        try {
            String fileURL = request.getFileURL();
            String newFileURL = fileURL;
            while (true) {
                int responseCode = connection.getResponseCode();
                if (responseCode >= 400) {
                    throw processDownloadError(connection, newFileURL, responseCode);
                }
                checkDownloadRedirect(connection, newFileURL, responseCode);
                boolean redirect = responseCode == HttpURLConnection.HTTP_MOVED_TEMP
                    || responseCode == HttpURLConnection.HTTP_MOVED_PERM
                    || responseCode == HttpURLConnection.HTTP_SEE_OTHER;
                if (redirect) {
                    newFileURL = connection.getHeaderField("Location");
                    String cookies = connection.getHeaderField("Set-Cookie");
                    connection.disconnect();
                    connection = (HttpURLConnection) new URL(newFileURL).openConnection();
                    decorateDownloadConnection(connection, request);
                    if (cookies != null) {
                        connection.setRequestProperty("Cookie", cookies);
                    }
                } else {
                    break;
                }
            }
            String disposition = connection.getHeaderField("Content-Disposition");
            String originalFileName = getDownloadFileName(newFileURL, disposition);
            String newFileName = makeDownloadFileName(disposition, newFileURL, fileName);
            File storeFile = storeLocation
                .toPath()
                .resolve(newFileName)
                .toFile();
            EzyFileUtil.createFileIfNotExists(storeFile);
            try (
                InputStream inputStream = decorateInputStream(
                    connection,
                    connection.getInputStream()
                );
                OutputStream outputStream = Files.newOutputStream(storeFile.toPath())
            ) {
                int bytesRead;
                byte[] buffer = new byte[1024];
                while ((bytesRead = inputStream.read(buffer)) != -1) {
                    if (cancellationToken.isCancelled()) {
                        break;
                    }
                    outputStream.write(buffer, 0, bytesRead);
                }
            }
            if (cancellationToken.isCancelled()) {
                throw new DownloadCancelledException(fileURL);
            }
            return new DownloadFileResult(originalFileName, newFileName);
        } finally {
            connection.disconnect();
        }
    }

    private void decorateDownloadConnection(
        HttpURLConnection connection,
        DownloadRequest request
    ) {
        decorateConnection(
            connection,
            request.getConnectTimeout(),
            request.getReadTimeout(),
            request.getHeaders()
        );
    }

    private InputStream decorateInputStream(
        HttpURLConnection connection,
        InputStream inputStream
    ) throws Exception {
        return decorateInputStream(
            connection.getHeaderField(CONTENT_ENCODING),
            inputStream
        );
    }

    private InputStream decorateInputStream(
        String contentEncoding,
        InputStream inputStream
    ) throws IOException {
        if (inputStream == null) {
            return null;
        }
        ContentEncoding contentEncodingEnum = ContentEncoding
            .ofValue(contentEncoding);
        if (contentEncodingEnum == ContentEncoding.GZIP) {
            return new GZIPInputStream(inputStream);
        }
        return inputStream;
    }

    private void checkDownloadRedirect(
        HttpURLConnection connection,
        String fileURL,
        int responseCode
    ) {
        if (followRedirects || responseCode < 300 || responseCode >= 400) {
            return;
        }
        String location = connection.getHeaderField("Location");
        logger.debug(
            "download redirect is not followed: {} - {} - {}",
            fileURL,
            responseCode,
            location
        );
        throw new HttpRequestException(
            responseCode,
            Collections.singletonMap("location", location)
        );
    }

    private Exception processDownloadError(
        HttpURLConnection connection,
        String fileURL,
        int responseCode
    ) throws Exception {
        InputStream inputStream = decorateInputStream(
            connection,
            connection.getErrorStream()
        );
        Object responseBody = "";
        if (inputStream != null) {
            try {
                int contentLength = connection.getContentLength();
                responseBody = deserializeResponseBody(
                    null,
                    contentLength,
                    inputStream,
                    null
                );
            } finally {
                inputStream.close();
            }
        }
        logger.debug(
            "download error: {} - {} - {}",
            fileURL,
            responseCode,
            responseBody
        );
        return translateErrorCode(responseCode, responseBody);
    }

    private static String makeDownloadFileName(
        String contentDisposition,
        String fileURL,
        String fileName
    ) {
        String originalFileName = getDownloadFileName(fileURL, contentDisposition);
        String fileExtension = getFileExtension(originalFileName);
        return isBlank(fileExtension)
            ? fileName
            : fileName + "." + fileExtension;
    }

    public static String getDownloadFileName(
        String fileURL,
        String contentDisposition
    ) {
        String answer = null;
        if (contentDisposition != null) {
            String prefix = "filename=";
            int startIndex = contentDisposition.indexOf(prefix);
            if (startIndex >= 0) {
                int quoteCount = 0;
                int quotesCount = 0;
                StringBuilder builder = new StringBuilder();
                for (int i = startIndex + prefix.length(); i < contentDisposition.length(); ++i) {
                    char ch = contentDisposition.charAt(i);
                    if (ch == ';') {
                        break;
                    }
                    if (ch == '\'') {
                        if ((++quoteCount) >= 2) {
                            break;
                        }
                    } else if (ch == '\"') {
                        if ((++quotesCount) >= 2) {
                            break;
                        }
                    } else {
                        builder.append(ch);
                    }
                }
                answer = builder.toString().trim();
            }
        }
        if (EzyStrings.isBlank(answer)) {
            answer = fileURL.substring(fileURL.lastIndexOf("/") + 1);
        }
        if (answer.contains("?")) {
            answer = answer.substring(0, answer.indexOf('?'));
        }
        return answer;
    }

    public <T> T callUpload(
        UploadRequest request
    ) throws Exception {
        ResponseEntity response = upload(request);
        return getResponseBody(response);
    }

    public <T> T callUpload(
        UploadRequest request,
        UploadCancellationToken cancellationToken
    ) throws Exception {
        ResponseEntity response = upload(request, cancellationToken);
        return getResponseBody(response);
    }

    public ResponseEntity upload(
        UploadRequest request
    ) throws Exception {
        return upload(
            request,
            UploadCancellationToken.ALWAYS_RUN
        );
    }

    @SuppressWarnings("MethodLength")
    public ResponseEntity upload(
        UploadRequest request,
        UploadCancellationToken cancellationToken
    ) throws Exception {
        String filePath = request.getFilePath();
        InputStream requestInputStream = request.getInputStream();
        if (filePath == null && requestInputStream == null) {
            throw new IllegalArgumentException(
                "upload required a file path or in input stream"
            );
        }
        Path path = requestInputStream == null
            ? Paths.get(filePath)
            : null;
        HttpURLConnection connection = connect(request.getURL());
        try {
            connection.setDoOutput(true);
            connection.setRequestMethod(request.getMethod().toString());
            decorateUploadConnection(connection, request);
            boolean multipart = request.isMultipart();
            String boundary = null;
            if (multipart) {
                boundary = Long.toHexString(System.currentTimeMillis());
                connection.setRequestProperty(
                    "Content-Type",
                    "multipart/form-data; boundary=" + boundary
                );
            } else {
                if (connection.getRequestProperty(Headers.CONTENT_TYPE) == null) {
                    connection.setRequestProperty(
                        Headers.CONTENT_TYPE,
                        ContentTypes.APPLICATION_OCTET_STREAM
                    );
                }
                long contentLength = request.getContentLength();
                if (contentLength < 0 && requestInputStream == null) {
                    contentLength = Files.size(path);
                }
                if (contentLength >= 0) {
                    connection.setFixedLengthStreamingMode(contentLength);
                } else {
                    connection.setChunkedStreamingMode(0);
                }
            }
            OutputStream outputStream = connection.getOutputStream();
            PrintWriter writer = new PrintWriter(
                new OutputStreamWriter(outputStream, StandardCharsets.UTF_8),
                true
            );
            if (multipart) {
                writer.append("--").append(boundary).append("\r\n");
                String fileName = request.getFileName();
                if (isBlank(fileName)) {
                    fileName = filePath != null
                        ? EzyFileUtil.getFileName(filePath)
                        : "unknown";
                }
                writer
                    .append("Content-Disposition: form-data; name=\"")
                    .append(request.getFieldName())
                    .append("\"; filename=\"")
                    .append(fileName)
                    .append("\"\r\n");
                writer.append("Content-Type: application/octet-stream\r\n\r\n");
                writer.flush();
            }
            InputStream inputStream = requestInputStream;
            if (inputStream == null) {
                inputStream = Files.newInputStream(path);
            }
            try {
                byte[] buffer = new byte[UPLOAD_BUFFER_SIZE];
                int bytesRead;
                while ((bytesRead = inputStream.read(buffer)) != -1) {
                    if (cancellationToken.isCancelled()) {
                        break;
                    }
                    outputStream.write(buffer, 0, bytesRead);
                }
                if (cancellationToken.isCancelled()) {
                    throw new UploadCancelledException(filePath);
                }
                outputStream.flush();
            } finally {
                if (requestInputStream == null) {
                    inputStream.close();
                }
            }
            if (multipart) {
                writer
                    .append("\r\n")
                    .append("--")
                    .append(boundary)
                    .append("--")
                    .append("\r\n");
            }
            writer.flush();
            writer.close();
            return processConnectionResponse(
                connection,
                request.getResponseTypes()
            );
        } finally {
            connection.disconnect();
        }
    }

    private void decorateUploadConnection(
        HttpURLConnection connection,
        UploadRequest request
    ) {
        decorateConnection(
            connection,
            request.getConnectTimeout(),
            request.getReadTimeout(),
            request.getHeaders()
        );
    }

    private void decorateConnection(
        HttpURLConnection connection,
        int connectTimeout,
        int readTimeout,
        MultiValueMap requestHeaders
    ) {
        if (!followRedirects) {
            connection.setInstanceFollowRedirects(false);
        }
        connection.setConnectTimeout(
            connectTimeout > 0
                ? connectTimeout
                : defaultConnectTimeout
        );
        connection.setReadTimeout(
            readTimeout > 0
                ? readTimeout
                : defaultReadTimeout
        );
        if (requestHeaders != null) {
            Map<String, String> encodedHeaders = requestHeaders.toMap();
            for (Entry<String, String> requestHeader
                : encodedHeaders.entrySet()
            ) {
                connection.setRequestProperty(
                    requestHeader.getKey(),
                    requestHeader.getValue()
                );
            }
        }
        if (connection.getRequestProperty(USER_AGENT) == null) {
            connection.setRequestProperty(USER_AGENT, defaultUserAgent);
        }
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder implements EzyBuilder<HttpClient> {

        protected int readTimeout;
        protected int connectTimeout;
        protected String userAgent;
        protected boolean followRedirects;
        protected ObjectMapper objectMapper;
        protected Object stringConverter;
        protected DataConverters dataConverters;
        protected final List<Object> bodyConverterList;
        protected final Map<String, Object> bodyConverterMap;

        public Builder() {
            this.readTimeout = 15 * 1000;
            this.connectTimeout = 15 * 1000;
            this.followRedirects = true;
            this.bodyConverterList = new ArrayList<>();
            this.bodyConverterMap = new HashMap<>();
        }

        public Builder readTimeout(int readTimeout) {
            this.readTimeout = readTimeout;
            return this;
        }

        public Builder connectTimeout(int connectTimeout) {
            this.connectTimeout = connectTimeout;
            return this;
        }

        public Builder userAgent(String userAgent) {
            this.userAgent = userAgent;
            return this;
        }

        public Builder followRedirects(boolean followRedirects) {
            this.followRedirects = followRedirects;
            return this;
        }

        public Builder objectMapper(Object objectMapper) {
            if (objectMapper instanceof ObjectMapper) {
                this.objectMapper = (ObjectMapper) objectMapper;
            }
            return this;
        }

        public Builder setStringConverter(Object converter) {
            this.stringConverter = converter;
            return this;
        }

        public Builder addBodyConverter(Object converter) {
            this.bodyConverterList.add(converter);
            return this;
        }

        public Builder addBodyConverter(String contentType, Object converter) {
            this.bodyConverterMap.put(contentType, converter);
            return this;
        }

        public Builder addBodyConverters(List<?> converters) {
            this.bodyConverterList.addAll(converters);
            return this;
        }

        public Builder addBodyConverters(Map<String, Object> converterByContentType) {
            this.bodyConverterMap.putAll(converterByContentType);
            return this;
        }

        @Override
        public HttpClient build() {
            if (objectMapper == null) {
                this.objectMapper = new ObjectMapperBuilder().build();
            }
            this.dataConverters = new DataConverters(objectMapper);
            if (stringConverter != null) {
                this.dataConverters.setStringConverter(stringConverter);
            }
            this.dataConverters.addBodyConverters(bodyConverterList);
            this.dataConverters.addBodyConverters(bodyConverterMap);
            return new HttpClient(this);
        }
    }
}
