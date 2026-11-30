package dev.sylvain.planning.api;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.service.BusinessError;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.Test;

class BusinessErrorMapperTest {

    private final BusinessErrorMapper mapper = new BusinessErrorMapper();

    @Test
    void codedRefusalCarriesItsCodeToTheScreen() {
        Response response = mapper.toResponse(BusinessError.Invalid.coded("ESPACE_CODE_INCORRECT", "Code incorrect."));

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getEntity()).isEqualTo(new ValidationError("Code incorrect.", "ESPACE_CODE_INCORRECT"));
    }

    @Test
    void plainRefusalHasNoCode() {
        Response response = mapper.toResponse(new BusinessError.Invalid("Nom requis."));

        assertThat(response.getEntity()).isEqualTo(new ValidationError("Nom requis.", null));
    }
}
