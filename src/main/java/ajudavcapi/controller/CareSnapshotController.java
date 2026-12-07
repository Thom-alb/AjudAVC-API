package ajudavcapi.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ajudavcapi.domain.dto.sync.CareSnapshotPayload;
import ajudavcapi.service.store.CareStore;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/sync")
public class CareSnapshotController {

    private final CareStore careStore;

    public CareSnapshotController(CareStore careStore) {
        this.careStore = careStore;
    }

    public record ImportSnapshotResponse(
            String status,
            Integer schemaVersion,
            String version) {
    }

    @GetMapping("/export")
    public ResponseEntity<CareSnapshotPayload> exportSnapshot(
            @RequestParam(required = false) String deviceId,
            @RequestHeader(value = "X-Device-Id", required = false) String headerDeviceId) {

        String resolvedDeviceId = (deviceId != null && !deviceId.isBlank())
                ? deviceId.trim()
                : (headerDeviceId != null && !headerDeviceId.isBlank() ? headerDeviceId.trim() : null);

        CareSnapshotPayload payload = careStore.exportSnapshot(resolvedDeviceId);
        return ResponseEntity.ok(payload);
    }

    @PostMapping("/import")
    public ResponseEntity<ImportSnapshotResponse> importSnapshot(
            @Valid @RequestBody CareSnapshotPayload payload) {

        careStore.importSnapshot(payload);

        ImportSnapshotResponse body = new ImportSnapshotResponse(
                "imported",
                payload.getSchemaVersion(),
                payload.getVersion() != null ? payload.getVersion() : "");

        return ResponseEntity.status(HttpStatus.OK).body(body);
    }
}