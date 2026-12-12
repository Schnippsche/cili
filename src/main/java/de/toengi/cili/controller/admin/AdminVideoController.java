package de.toengi.cili.controller.admin;

import de.toengi.cili.exception.ResourceNotFoundException;
import de.toengi.cili.model.entity.Resource;
import de.toengi.cili.repository.ResourceRepository;
import de.toengi.cili.service.VideoWorkflowOrchestrator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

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

    private final ResourceRepository resourceRepository;
    private final VideoWorkflowOrchestrator orchestrator;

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
}
