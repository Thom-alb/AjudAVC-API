package ajudavcapi.domain.entity;

import java.time.LocalDate;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

import ajudavcapi.domain.enums.StrokeType;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class StrokeEntity {

    private Long id;

    private StrokeType strokeType;

    private LocalDate strokeDate;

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
        if (o == null) {
            return false;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        return id != null && id.equals(((StrokeEntity) o).getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
