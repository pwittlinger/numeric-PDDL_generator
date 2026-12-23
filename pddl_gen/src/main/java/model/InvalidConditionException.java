package model;

/**
 * Thrown when a data condition is syntactically valid but cannot be used, for example a categorical value that
 * is not declared in the model. The constraint that contains it is skipped.
 */
public class InvalidConditionException extends RuntimeException {
  public InvalidConditionException(String message) {
    super(message);
  }
}
