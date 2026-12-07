package ajudavcapi.domain.dto.group;

import ajudavcapi.domain.dto.patient.CreatePatientDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

public record CreateGroupDTO(

    @NotBlank(message = "O nome do grupo é obrigatório.")
    @Schema(description = "Nome do grupo de cuidado.")
    String name,

    @Schema(description = "Indica se o próprio usuário autenticado é o paciente do grupo (autogestão).", defaultValue = "false")
    Boolean selfPatient,

    @Valid
    @Schema(description = "Dados opcionais do paciente associados ao grupo.")
    CreatePatientDTO patient

) {
    public CreateGroupDTO(String name, CreatePatientDTO patient) {
        this(name, false, patient);
    }

    public boolean isSelfPatient() {
        return Boolean.TRUE.equals(selfPatient);
    }
}