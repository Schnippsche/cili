package de.toengi.cili.service;

import de.toengi.cili.model.entity.Resource;
import de.toengi.cili.repository.ResourceRepository;
import de.toengi.cili.service.storage.StorageService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.support.ResourceRegion;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StreamServiceTest {

    static final long FILE_SIZE = 25L * 1024 * 1024;
    static final long MAX_CHUNK = StreamService.MAX_CHUNK;

    Path file;
    StreamService service;

    @BeforeEach
    void setUp() throws Exception {
        file = Files.createTempFile("stream", ".mp4");
        try (RandomAccessFile raf = new RandomAccessFile(file.toFile(), "rw")) {
            raf.setLength(FILE_SIZE);
        }
        ResourceRepository repo = mock(ResourceRepository.class);
        StorageService storage = mock(StorageService.class);
        when(repo.findById(1L)).thenReturn(Optional.of(
                Resource.builder().id(1L).storedName("x").mimeType("video/mp4").build()));
        when(storage.resolveLocalPath("x")).thenReturn(Optional.of(file));
        service = new StreamService(repo, storage);
    }

    @AfterEach
    void tearDown() throws Exception {
        Files.deleteIfExists(file);
    }

    private ResponseEntity<ResourceRegion> request(String range) throws Exception {
        HttpHeaders headers = new HttpHeaders();
        if (range != null) headers.set(HttpHeaders.RANGE, range);
        return service.stream(1L, headers, 1L);
    }

    @Test
    void noRange_returns200WithWholeFile() throws Exception {
        var resp = request(null);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody().getPosition()).isZero();
        assertThat(resp.getBody().getCount()).isEqualTo(FILE_SIZE);
    }

    @Test
    void openEndedRange_isCappedToMaxChunk() throws Exception {
        var resp = request("bytes=0-");
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.PARTIAL_CONTENT);
        assertThat(resp.getBody().getPosition()).isZero();
        assertThat(resp.getBody().getCount()).isEqualTo(MAX_CHUNK);
    }

    @Test
    void openEndedRange_nearEnd_returnsRemainder() throws Exception {
        long start = FILE_SIZE - 1000;
        var resp = request("bytes=" + start + "-");
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.PARTIAL_CONTENT);
        assertThat(resp.getBody().getPosition()).isEqualTo(start);
        assertThat(resp.getBody().getCount()).isEqualTo(1000);
    }

    @Test
    void explicitRange_isHonouredExactly() throws Exception {
        var resp = request("bytes=100-20000000");
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.PARTIAL_CONTENT);
        assertThat(resp.getBody().getPosition()).isEqualTo(100);
        assertThat(resp.getBody().getCount()).isEqualTo(20000000 - 100 + 1);
    }

    @Test
    void isOpenEndedRange_detectsOnlyOpenForm() {
        assertThat(StreamService.isOpenEndedRange("bytes=0-")).isTrue();
        assertThat(StreamService.isOpenEndedRange("bytes=12345-")).isTrue();
        assertThat(StreamService.isOpenEndedRange("bytes=0-99")).isFalse();
        assertThat(StreamService.isOpenEndedRange("bytes=-500")).isFalse();
        assertThat(StreamService.isOpenEndedRange(null)).isFalse();
    }
}
