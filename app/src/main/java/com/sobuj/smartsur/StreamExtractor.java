package com.sobuj.smartsur;

import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.downloader.Request;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.VideoStream;
import org.schabi.newpipe.extractor.stream.AudioStream;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.RequestBody;

public final class StreamExtractor {

    private static boolean initialized = false;
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build();

    public static class Result {
        public final String videoUrl;
        public final String audioUrl;
        public final String hlsUrl;
        public final String title;

        public Result(String videoUrl, String audioUrl, String hlsUrl, String title) {
            this.videoUrl = videoUrl;
            this.audioUrl = audioUrl;
            this.hlsUrl = hlsUrl;
            this.title = title;
        }
    }

    private static synchronized void init() {
        if (initialized) return;
        NewPipe.init(new Downloader() {
            @Override
            public Response execute(Request request) throws IOException, ReCaptchaException {
                okhttp3.Request.Builder rb = new okhttp3.Request.Builder()
                        .url(request.url())
                        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36");
                for (Map.Entry<String, List<String>> e : request.headers().entrySet()) {
                    for (String v : e.getValue()) rb.addHeader(e.getKey(), v);
                }
                String method = request.httpMethod();
                byte[] data = request.dataToSend();
                if ("POST".equalsIgnoreCase(method) && data != null) {
                    rb.post(RequestBody.create(data));
                } else {
                    rb.method(method, null);
                }
                try (okhttp3.Response res = CLIENT.newCall(rb.build()).execute()) {
                    if (res.code() == 429) {
                        throw new ReCaptchaException("reCaptcha Challenge requested", request.url());
                    }
                    String body = res.body() != null ? res.body().string() : "";
                    return new Response(res.code(), res.message(), res.headers().toMultimap(), body, res.request().url().toString());
                }
            }
        });
        initialized = true;
    }

    public static Result extract(String videoId) throws Exception {
        init();
        String url = "https://www.youtube.com/watch?v=" + videoId;
        StreamInfo info = StreamInfo.getInfo(ServiceList.YouTube, url);

        String bestMuxed = null;
        int bestHeight = 0;
        for (VideoStream vs : info.getVideoStreams()) {
            if (!vs.isVideoOnly() && vs.getHeight() >= bestHeight && vs.getHeight() <= 720) {
                bestHeight = vs.getHeight();
                bestMuxed = vs.getContent();
            }
        }
        String bestAudio = null;
        int bestBitrate = 0;
        for (AudioStream as : info.getAudioStreams()) {
            if (as.getAverageBitrate() >= bestBitrate) {
                bestBitrate = as.getAverageBitrate();
                bestAudio = as.getContent();
            }
        }
        String hls = info.getHlsUrl();
        return new Result(bestMuxed, bestAudio, hls, info.getName());
    }
}
