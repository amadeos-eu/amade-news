package eu.amadeos.apps.news.images;

import eu.amadeos.apps.news.net.Http;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class ImageCacheTest {
    @TempDir
    Path dir;

    @Test
    void manyPicturesAreDownloadedAFewAtATime() throws Exception {
        byte[] png = png();
        AtomicInteger running = new AtomicInteger();
        AtomicInteger most = new AtomicInteger();
        Http slowLine = (URI uri, Map<String, String> headers) -> {
            most.accumulateAndGet(running.incrementAndGet(), Math::max);
            try {
                Thread.sleep(20);
            } finally {
                running.decrementAndGet();
            }
            return new Http.Response(200, uri, Map.of("content-type", "image/png"), png);
        };
        int pictures = 40;
        CountDownLatch ready = new CountDownLatch(pictures);
        try (ExecutorService background = Executors.newVirtualThreadPerTaskExecutor()) {
            ImageCache cache = new ImageCache(slowLine, dir, background, Runnable::run, Clock.systemUTC());
            for (int i = 0; i < pictures; i++) {
                assertTrue(cache.get("https://example.org/" + i + ".png", 16, 16, true, ready::countDown).isEmpty());
            }
            assertTrue(ready.await(30, TimeUnit.SECONDS));
            assertEquals(ImageCache.DOWNLOADS, most.get(), "never more downloads at once than the limit");
            assertTrue(cache.get("https://example.org/7.png", 16, 16, true, () -> { }).isPresent());
            assertTrue(cache.file("https://example.org/7.png").isPresent());
        }
    }

    private static byte[] png() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(64, 48, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }
}
