package no.nav.oebs.api.scim.extension;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;
import org.apache.directory.scim.spec.annotation.ScimAttribute;
import org.apache.directory.scim.spec.annotation.ScimExtensionType;
import org.apache.directory.scim.spec.resources.ScimExtension;
import org.apache.directory.scim.spec.schema.Schema;

import java.io.Serial;

/**
 * NAV OeBS-spesifikk SCIM-extension for bruker.
 * URN: urn:ietf:params:scim:schemas:extension:nav:oebs:2.0:User
 */
@Data
@ScimExtensionType(
    id = NavOebsExtension.URN,
    name = "NavOebsExtension",
    description = "NAV OeBS-spesifikke brukerattributter"
)
public class NavOebsExtension implements ScimExtension {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String URN = "urn:ietf:params:scim:schemas:extension:nav:oebs:2.0:User";

    @ScimAttribute(
        description = "Fullmakt tildelt brukeren i OeBS",
        mutability = Schema.Attribute.Mutability.READ_WRITE
    )
    private String fullmakt;

    @ScimAttribute(
        description = "Indikerer om brukeren skal ha skjermet-tilgang for behandling av egenansatte",
        mutability = Schema.Attribute.Mutability.READ_ONLY
    )
    private Boolean egenansatt;

    @ScimAttribute(
        description = "Indikerer om brukeren er økonomibruker, beregnet av OeBS",
        mutability = Schema.Attribute.Mutability.READ_ONLY
    )
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Boolean okonomibruker;

    @ScimAttribute(
        description = "Sett til true for å trigge generering av nytt passord for brukeren i OEBS. Kun skrivbar — returneres aldri i GET-responsen.",
        mutability = Schema.Attribute.Mutability.WRITE_ONLY
    )
    private Boolean nyttPassord;

    @Override
    public String getUrn() {
        return URN;
    }
}
