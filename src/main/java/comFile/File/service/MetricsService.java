package comFile.File.service;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Service;

import java.util.function.Supplier;

@Service
public class MetricsService {
    private final MeterRegistry meterRegistry;
    private final Counter uploadCounter;
    private final Timer uploadTimer;

    public MetricsService(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
        this.uploadCounter = Counter.builder("files.uploaded.total")
                .description("Total files uploaded")
                .register(meterRegistry);
        this.uploadTimer = Timer.builder("files.upload.duration")
                .description("Time to upload and process file")
                .register(meterRegistry);
    }

    public void recordUpload() {
        uploadCounter.increment();
    }

    public <T> T recordUploadTime(Supplier<T> supplier) {
        return uploadTimer.record(supplier);
    }
}
