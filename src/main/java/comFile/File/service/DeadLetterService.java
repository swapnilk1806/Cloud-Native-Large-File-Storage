package comFile.File.service;

import comFile.File.entity.DeadLetterEntry;
import comFile.File.repository.DeadLetterRepository;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class DeadLetterService {
    private final DeadLetterRepository dlqRepo;

    public DeadLetterService(DeadLetterRepository dlqRepo) {
        this.dlqRepo = dlqRepo;
    }

    public void push(UUID fileId, String uploadId, String reason, Exception e) {
        DeadLetterEntry entry = new DeadLetterEntry();
        entry.setFileId(fileId);
        entry.setUploadId(uploadId);
        entry.setReason(reason);
        entry.setStackTrace(ExceptionUtils.getStackTrace(e));
        entry.setRetryCount(0);
        entry.setCreatedAt(LocalDateTime.now());
        dlqRepo.save(entry);
    }

    @Scheduled(fixedDelay = 3600000) // 1 hour
    public void retryFailed() {
        List<DeadLetterEntry> entries = dlqRepo.findByRetryCountLessThanOrderByCreatedAtAsc(5);
        for (DeadLetterEntry entry : entries) {
            try {
                // In a real system, attempt reprocessing logic here
                dlqRepo.delete(entry);
            } catch (Exception e) {
                entry.setRetryCount(entry.getRetryCount() + 1);
                entry.setLastAttempt(LocalDateTime.now());
                dlqRepo.save(entry);
            }
        }
    }
}
