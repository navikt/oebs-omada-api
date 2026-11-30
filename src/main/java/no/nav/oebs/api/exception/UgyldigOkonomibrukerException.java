package no.nav.oebs.api.exception;

public class UgyldigOkonomibrukerException extends IllegalStateException {

    public UgyldigOkonomibrukerException() {
        super("OKONOMIBRUKER fra databaseviewet må være Y eller N");
    }
}
