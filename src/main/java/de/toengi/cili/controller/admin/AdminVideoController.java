package de.toengi.cili.controller.admin;

import de.toengi.cili.exception.ResourceNotFoundException;
import de.toengi.cili.model.entity.Resource;
import de.toengi.cili.model.enums.ProcessingJobStatus;
import de.toengi.cili.model.enums.ProcessingJobType;
import de.toengi.cili.repository.ProcessingJobRepository;
import de.toengi.cili.repository.ResourceRepository;
import de.toengi.cili.service.VideoWorkflowOrchestrator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * Startet die Video-Verarbeitung (Analyse → Transcode/Remux) für ein bereits gespeichertes
 * Video erneut — z. B. wenn der Workflow beim Upload verloren ging oder ältere MKVs nachträglich
 * nach MP4 umgepackt werden sollen. Whisper wird dabei nicht erneut angestoßen.
 */
@RestController
@RequestMapping("/api/admin/resources")
@RequiredArgsConstructor
@Slf4j
public class AdminVideoController {

    private static final String MKV_MIME = "video/x-matroska";
    private static final List<ProcessingJobType> VIDEO_JOB_TYPES =
            List.of(ProcessingJobType.VIDEO_ANALYSIS, ProcessingJobType.VIDEO_TRANSCODE);
    private static final List<ProcessingJobStatus> ACTIVE_STATUSES =
            List.of(ProcessingJobStatus.PENDING, ProcessingJobStatus.RUNNING);

    private final ResourceRepository resourceRepository;
    private final ProcessingJobRepository jobRepository;
    private final VideoWorkflowOrchestrator orchestrator;

    public record BulkReprocessResult(int queued, int skipped) {}

    @PostMapping("/{id}/reprocess-video")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void reprocessVideo(@PathVariable Long id) {
        Resource resource = resourceRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Resource", id));
        String mime = resource.getMimeType();
        if (mime == null || !mime.startsWith("video/")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Resource ist kein Video");
        }
        log.info("Video-Neuverarbeitung angestoßen für resource {} ('{}')", id, resource.getOriginalName());
        orchestrator.enqueueVideoWorkflowWithoutWhisper(id);
    }

    /**
     * Reiht alle noch als MKV gespeicherten Videos zur Analyse + Remux/Transcode nach MP4 ein.
     * Nach erfolgreichem Umpacken heißen sie ".mp4" und fallen bei einem erneuten Aufruf heraus.
     * MKVs, die beim Upload ohne Video-MIME (application/octet-stream) gespeichert wurden,
     * bekommen vorher "video/x-matroska". Videos mit laufendem Video-Job werden übersprungen.
     */
    @PostMapping("/reprocess-mkv")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public BulkReprocessResult reprocessAllMkv() {
        int queued = 0;
        int skipped = 0;
        for (Resource resource : resourceRepository.findByOriginalNameEndingWithIgnoreCase(".mkv")) {
            if (jobRepository.existsByResourceIdAndTypeInAndStatusIn(resource.getId(), VIDEO_JOB_TYPES, ACTIVE_STATUSES)) {
                skipped++;
                continue;
            }
            String mime = resource.getMimeType();
            if (mime == null || !mime.startsWith("video/")) {
                resource.setMimeType(MKV_MIME);
                resourceRepository.save(resource);
            }
            orchestrator.enqueueVideoWorkflowWithoutWhisper(resource.getId());
            queued++;
        }
        log.info("MKV-Massenumwandlung: {} eingereiht, {} übersprungen (Job läuft bereits)", queued, skipped);
        return new BulkReprocessResult(queued, skipped);
    }
}
