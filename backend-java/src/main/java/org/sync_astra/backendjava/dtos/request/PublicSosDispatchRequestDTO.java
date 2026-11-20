package org.sync_astra.backendjava.dtos.request;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PublicSosDispatchRequestDTO {
    @NotBlank(message = "El rol de destino es obligatorio")
    private String targetRole;

    private Integer auxiliaryIndex;

    private Double latitude;
    private Double longitude;
    private Double gpsAccuracyMeters;
}
