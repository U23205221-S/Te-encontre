package org.sync_astra.backendjava.dtos.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PublicSosDispatchResponseDTO {
    private UUID alertUuid;
    private String targetRole;
    private String targetLabel;
    private String message;
}
