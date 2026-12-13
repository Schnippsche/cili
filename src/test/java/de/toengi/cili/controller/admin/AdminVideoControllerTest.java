package de.toengi.cili.controller.admin;

import de.toengi.cili.model.entity.Resource;
import de.toengi.cili.repository.ProcessingJobRepository;
import de.toengi.cili.repository.ResourceRepository;
import de.toengi.cili.service.VideoWorkflowOrchestrator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminVideoControllerTest {

    @Mock ResourceRepository resourceRepository;
    @Mock ProcessingJobRepository jobRepository;
    @Mock VideoWorkflowOrchestrator orchestrator;
    @InjectMocks AdminVideoController controller;

    private static Resource res(long id, String name, String mime) {
        return Resource.builder().id(id).originalName(name).storedName("uuid-" + id).mimeType(mime).build();
    }

    @Test
    void reprocessAllMkv_enqueuesEveryMkvAndFixesGenericMime() {
        Resource videoMime = res(1L, "Film1.mkv", "video/x-matroska");
        Resource genericMime = res(2L, "Film2.MKV", "application/octet-stream");
        when(resourceRepository.findByOriginalNameEndingWithIgnoreCase(".mkv"))
                .thenReturn(List.of(videoMime, genericMime));
        when(jobRepository.existsByResourceIdAndTypeInAndStatusIn(any(), anyList(), anyList())).thenReturn(false);

        AdminVideoController.BulkReprocessResult result = controller.reprocessAllMkv();

        assertThat(result.queued()).isEqualTo(2);
        assertThat(result.skipped()).isZero();
        // Ohne video/-MIME würde der Player/Workflow die Datei nicht als Video behandeln
        assertThat(genericMime.getMimeType()).isEqualTo("video/x-matroska");
        verify(resourceRepository).save(genericMime);
        verify(resourceRepository, never()).save(videoMime);
        verify(orchestrator).enqueueVideoWorkflowWithoutWhisper(1L);
        verify(orchestrator).enqueueVideoWorkflowWithoutWhisper(2L);
    }

    @Test
    void reprocessAllMkv_skipsVideosWithActiveVideoJob() {
        when(resourceRepository.findByOriginalNameEndingWithIgnoreCase(".mkv"))
                .thenReturn(List.of(res(1L, "a.mkv", "video/x-matroska"), res(2L, "b.mkv", "video/x-matroska")));
        when(jobRepository.existsByResourceIdAndTypeInAndStatusIn(eq(1L), anyList(), anyList())).thenReturn(true);
        when(jobRepository.existsByResourceIdAndTypeInAndStatusIn(eq(2L), anyList(), anyList())).thenReturn(false);

        AdminVideoController.BulkReprocessResult result = controller.reprocessAllMkv();

        assertThat(result.queued()).isEqualTo(1);
        assertThat(result.skipped()).isEqualTo(1);
        verify(orchestrator, never()).enqueueVideoWorkflowWithoutWhisper(1L);
        verify(orchestrator).enqueueVideoWorkflowWithoutWhisper(2L);
    }
}
