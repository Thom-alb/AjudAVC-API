package ajudavcapi.domain.entity;

import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

import ajudavcapi.domain.enums.DiseaseType;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class DiseaseEntity {

    private Long id;
    private DiseaseType type;

    @JsonIgnore
    private PatientEntity patient;

    @JsonProperty("patientId")
    public Long getPatientId() {
        return this.patient != null ? this.patient.getId() : null;
    }

    @JsonProperty("patientId")
    public void setPatientId(Long patientId) {
        if (patientId != null) {
            if (this.patient == null) {
                this.patient = new PatientEntity();
            }
            this.patient.setId(patientId);
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        DiseaseEntity that = (DiseaseEntity) o;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}