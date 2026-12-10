package ma.youcode.affiliatelink.common.exception;

/** A request that is well-formed JSON but unusable for a rule that bean validation cannot see (D-07: 400). */
public class InvalidRequestException extends RuntimeException {
    public InvalidRequestException(String message) {
        super(message);
    }
}
