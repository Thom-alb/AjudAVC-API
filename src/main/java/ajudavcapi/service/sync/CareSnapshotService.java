package ajudavcapi.service.sync;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.Locale;

import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import ajudavcapi.domain.dto.sync.CareSnapshotPayload;
import ajudavcapi.domain.dto.sync.CareSnapshotPayload.CareSnapshotData;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CareSnapshotService {

    public static final int SUPPORTED_SCHEMA_VERSION = 1;
    public static final String CURRENT_SNAPSHOT_VERSION = "1.0.0";

    private final ObjectMapper canonicalMapper = JsonMapper.builder()
            .addModule(new JavaTimeModule())
            .configure(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY, true)
            .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true)
            .configure(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS, false)
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
            .build();

    // Se você já tiver um bean CareStore injetado, pode adicionar:
    // private final CareStore careStore;

    public CareSnapshotPayload buildSnapshot(CareSnapshotData data, String deviceId) {
        CareSnapshotData safeData = data != null ? data : new CareSnapshotData();
        String checksum = computeSha256(safeData);

        CareSnapshotPayload payload = new CareSnapshotPayload();
        payload.setSchemaVersion(SUPPORTED_SCHEMA_VERSION);
        payload.setVersion(CURRENT_SNAPSHOT_VERSION);
        payload.setExportedAt(OffsetDateTime.now());
        payload.setDeviceId(deviceId);
        payload.setSha256(checksum);
        payload.setData(safeData);
        return payload;
    }

    public CareSnapshotData validateAndExtractData(CareSnapshotPayload payload) {
        if (payload == null) {
            throw new IllegalArgumentException("Payload de snapshot inválido ou vazio.");
        }

        if (payload.getSchemaVersion() == null || payload.getSchemaVersion() != SUPPORTED_SCHEMA_VERSION) {
            throw new IllegalArgumentException(
                    "Versão de schema incompatível: esperado " + SUPPORTED_SCHEMA_VERSION
                            + ", recebido " + payload.getSchemaVersion() + ".");
        }

        if (payload.getData() == null) {
            throw new IllegalArgumentException("Bloco 'data' ausente no snapshot.");
        }

        if (payload.getSha256() == null || payload.getSha256().isBlank()) {
            throw new IllegalArgumentException("Checksum SHA-256 obrigatório para importação.");
        }

        String expectedHash = payload.getSha256().trim().toLowerCase(Locale.ROOT);
        String actualHash = computeSha256(payload.getData());

        byte[] expectedBytes = expectedHash.getBytes(StandardCharsets.UTF_8);
        byte[] actualBytes = actualHash.getBytes(StandardCharsets.UTF_8);

        if (!MessageDigest.isEqual(expectedBytes, actualBytes)) {
            throw new IllegalArgumentException(
                    "Falha na validação de integridade SHA-256: os dados do snapshot estão corrompidos ou foram alterados.");
        }

        return payload.getData();
    }

    public String computeSha256(CareSnapshotData data) {
        try {
            byte[] jsonBytes = canonicalMapper.writeValueAsBytes(data);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(jsonBytes);
            return HexFormat.of().formatHex(hashBytes);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Erro ao serializar dados para cálculo SHA-256.", e);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Algoritmo SHA-256 indisponível no ambiente Java.", e);
        }
    }
}