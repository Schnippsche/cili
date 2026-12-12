package de.toengi.cili.service;

import de.toengi.cili.exception.ResourceNotFoundException;
import de.toengi.cili.model.entity.Resource;
import de.toengi.cili.repository.ResourceRepository;
import de.toengi.cili.service.storage.StorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.ResourceRegion;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRange;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

@Service
@RequiredArgsConstructor
public class StreamService {

    // Max. Größe einer Antwort auf offene Ranges ("bytes=N-"). Klein halten: Browser hören bei
    // vollem Puffer mitten in der Antwort auf zu lesen; ohne Proxy-Buffering (NPM) blockiert dann
    // Tomcat und bricht nach connectionTimeout (20 s) ab → NS_ERROR_NET_PARTIAL_TRANSFER.
    // 2 MB sind in wenigen Sekunden übertragen, bevor der Browser pausiert.
    static final long MAX_CHUNK = 2 * 1024 * 1024L;
    public static final String BYTES = "bytes";

    private final ResourceRepository resourceRepository;
    private final StorageService storageService;

    @Transactional(readOnly = true)
    @PreAuthorize("hasPermission(#resourceId, 'RESOURCE', 'READ')")
    public ResponseEntity<ResourceRegion> stream(Long resourceId, HttpHeaders headers, Long userId)
            throws IOException {
        Resource resource = resourceRepository.findById(resourceId)
                .orElseThrow(() -> new ResourceNotFoundException("Resource", resourceId));

        Path path = storageService.resolveLocalPath(resource.getStoredName())
                .orElseThrow(() -> new IllegalStateException("Resource not stored locally"));

        FileSystemResource fileResource = new FileSystemResource(path);
        long contentLength = fileResource.contentLength();

        if (contentLength <= 0) {
            return ResponseEntity.noContent()
                    .header(HttpHeaders.ACCEPT_RANGES, BYTES)
                    .build();
        }

        return getResourceRegionResponseEntity(resource, fileResource, contentLength,
                headers.getRange(), headers.getFirst(HttpHeaders.RANGE));
    }

    /** Wirft, wenn die Resource fehlt oder der Benutzer sie nicht lesen darf. */
    @Transactional(readOnly = true)
    @PreAuthorize("hasPermission(#resourceId, 'RESOURCE', 'READ')")
    public void assertReadable(Long resourceId) {
        if (!resourceRepository.existsById(resourceId)) {
            throw new ResourceNotFoundException("Resource", resourceId);
        }
    }

    @Transactional(readOnly = true)
    public ResponseEntity<ResourceRegion> streamPublic(Long resourceId, HttpHeaders headers)
            throws IOException {
        Resource resource = resourceRepository.findById(resourceId)
                .orElseThrow(() -> new ResourceNotFoundException("Resource", resourceId));

        Path path = storageService.resolveLocalPath(resource.getStoredName())
                .orElseThrow(() -> new IllegalStateException("Resource not stored locally"));

        FileSystemResource fileResource = new FileSystemResource(path);
        long contentLength = fileResource.contentLength();

        if (contentLength <= 0) {
            return ResponseEntity.noContent()
                    .header(HttpHeaders.ACCEPT_RANGES, BYTES)
                    .build();
        }

        return getResourceRegionResponseEntity(resource, fileResource, contentLength,
                headers.getRange(), headers.getFirst(HttpHeaders.RANGE));
    }

    private ResponseEntity<ResourceRegion> getResourceRegionResponseEntity(Resource resource, FileSystemResource fileResource,
                                                                           long contentLength, List<HttpRange> ranges,
                                                                           String rawRangeHeader) {
        ResourceRegion region;
        HttpStatus status;
        if (ranges.isEmpty()) {
            // 200 muss den vollständigen Inhalt liefern — eine gekürzte 200-Antwort lässt Player
            // glauben, die Datei sei nur so lang wie der gelieferte Ausschnitt.
            region = new ResourceRegion(fileResource, 0, contentLength);
            status = HttpStatus.OK;
        } else {
            region = ranges.getFirst().toResourceRegion(fileResource);
            if (isOpenEndedRange(rawRangeHeader) && region.getCount() > MAX_CHUNK) {
                // Offene Ranges ("bytes=N-") in Häppchen beantworten: sonst hängt eine einzige
                // Antwort über die gesamte Datei, die mobile Browser nach Pufferfüllung nicht mehr
                // lesen — Proxies (NPM/Cloudflare) schließen die stillstehende Verbindung dann.
                region = new ResourceRegion(fileResource, region.getPosition(), MAX_CHUNK);
            }
            status = HttpStatus.PARTIAL_CONTENT;
        }

        String mimeStr = resource.getMimeType();
        MediaType contentType = (mimeStr != null && !mimeStr.isBlank())
                ? MediaType.parseMediaType(mimeStr)
                : MediaType.APPLICATION_OCTET_STREAM;

        return ResponseEntity.status(status)
                .contentType(contentType)
                .header(HttpHeaders.ACCEPT_RANGES, BYTES)
                .header("X-Content-Type-Options", "nosniff")
                .body(region);
    }

    /** true für eine einzelne Range der Form "bytes=N-" (ohne Endangabe). */
    static boolean isOpenEndedRange(String rawRangeHeader) {
        return rawRangeHeader != null && rawRangeHeader.trim().matches("(?i)bytes=\\s*\\d+\\s*-");
    }
}
