package org.sync_astra.backendjava.dtos.request;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ScanAlertPart2RequestDTO {
    private String dniReporter;
    private String phoneReporter;

    @Size(max = 500, message = "La descripción del encuentro no puede superar los 500 caracteres.")
    private String encounterDescription;
}
