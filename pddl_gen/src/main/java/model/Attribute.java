package model;

import java.util.*;

public class Attribute {

  private final String name;
  private String type;
  private double minValue, maxValue;

  // Lookup table of a categorical (enum) attribute. Codes 0..declaredCount-1 are the declared values in
  // declaration order. Values that only occur in the log are appended after them (see encodeObserved).
  private final Map<String, Integer> codeByLabel = new HashMap<>();
  private final List<String> labelByCode = new ArrayList<>();
  private int declaredCount = 0;

  public Attribute(String name) {
    this.name = name;
  }


  //Section: Evaluation and set up the attribute
  public void setEnumAttribute(String[] values) {
    this.type = "enum";
    for (String value : values) {
      if (codeByLabel.containsKey(value)) {
        System.out.println("Warning: value '" + value + "' is declared more than once for attribute '" + name + "'. Keeping the first one.");
        continue;
      }
      codeByLabel.put(value, labelByCode.size());
      labelByCode.add(value);
    }
    this.declaredCount = labelByCode.size();
  }

  public void setNumericAttribute(String type, double min, double max) {
    this.type = type;
    this.minValue = min;
    this.maxValue = max;
  }


  //Section: Categorical lookup table
  public boolean isCategorical() {
    return "enum".equals(type);
  }

  /**
   * @return the code of a value declared in the DECLARE model, or null if the value was not declared.
   */
  public Integer getDeclaredCode(String label) {
    Integer code = codeByLabel.get(label);
    return (code != null && code < declaredCount) ? code : null;
  }

  /**
   * Encodes a value read from the event log. A value that was not declared in the model gets the next free
   * code, so it never equals a declared value (and never satisfies an "is" condition), but can still be decoded.
   */
  public int encodeObserved(String label) {
    Integer code = codeByLabel.get(label);
    if (code == null) {
      code = labelByCode.size();
      codeByLabel.put(label, code);
      labelByCode.add(label);
      System.out.println("Warning: value '" + label + "' of categorical attribute '" + name
        + "' is not declared in the DECLARE model. Encoded as " + code + "; it matches no condition.");
    }
    return code;
  }

  /**
   * @return the value with the given code, or null if the code is unknown.
   */
  public String decode(int code) {
    return (code >= 0 && code < labelByCode.size()) ? labelByCode.get(code) : null;
  }

  public boolean isDeclaredCode(int code) {
    return code >= 0 && code < declaredCount;
  }

  /**
   * @return all values in code order: the declared values first, then the values only seen in the log.
   */
  public List<String> getLabels() {
    return Collections.unmodifiableList(labelByCode);
  }

  public List<String> getDeclaredLabels() {
    return Collections.unmodifiableList(labelByCode.subList(0, declaredCount));
  }

  @Override
  public boolean equals(Object o) {
    return o instanceof Attribute attribute && this.name.equals(attribute.getName());
  }

  @Override
  public String toString() {
    StringBuilder stringBuilder = new StringBuilder(name + " of type " + type + " with ");
    if (isCategorical()) {
      stringBuilder.append("values: [");
      for (int code = 0; code < declaredCount; code++) {
        stringBuilder.append(code == 0 ? "" : ", ").append(code).append("=").append(labelByCode.get(code));
      }
      stringBuilder.append("]\n");
    } else {
      stringBuilder.append("bounds: [").append(minValue).append(", ").append(maxValue).append("]\n");
    }
    return stringBuilder.append("\n").toString();
  }

  public String getName() {
    return name;
  }

  public String getType() {
    return type;
  }
}
