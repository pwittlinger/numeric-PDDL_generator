package model;

import java.util.*;

public class DeclareConstraint {
  
  private final DeclareTemplate template;
  private final String activationActivity, targetActivity;
  // The condition strings as written in the model. The two strings below them are rewritten during validation.
  private final String rawActivationCondition, rawTargetCondition;
  private String activationConditionString, targetConditionString;
  private ArrayList<Condition> activationConditionsList, targetConditionsList;

  public DeclareConstraint(DeclareTemplate template, String activationActivity, String activationCondition, String targetActivity, String targetCondition) {
    this.template = template;
    this.activationActivity = activationActivity;
    this.activationConditionString = activationCondition;
    this.rawActivationCondition = activationCondition;
    this.targetActivity = targetActivity;
    this.targetConditionString = targetCondition;
    this.rawTargetCondition = targetCondition;
    // The condition lists are parsed in assignConditionsToAttributes, once the attribute types are known.
  }

  private ArrayList<Condition> parseConditionList(String activityName, Activity activity, String conditionsString) {
    if (activityName == null || conditionsString == null) return null; // For unary constraints

    ArrayList<Condition> conditions = new ArrayList<>();

    if (conditionsString.toLowerCase().contains(" or ")) { // leave spaces _or_!
      throw new Error("Conditions with OR currently unsupported!");
    }

    // Split on the whole word "and" only, so attribute names and values such as "brand" or "standard" survive.
    String[] strings = conditionsString.split("(?i)\\s+and\\s+");
    for (String str : strings) {
      str = str.strip();
      // [prefix.attribute, operator, value]. A categorical value may contain spaces, so keep the rest whole.
      String[] parts = str.split("\\s+", 3);

      String parameterName = parts[0].replace("A.", "").replace("T.", "");

      Attribute attribute = activity == null ? null : activity.getAttribute(parameterName.toLowerCase());
      if (attribute != null && attribute.isCategorical()) {
        conditions.add(parseCategoricalCondition(activityName, parameterName, attribute, parts));
        continue;
      }

      OperatorType o = switch(parts[1]) {
        case ">" -> OperatorType.BIGGER;
        case ">=" -> OperatorType.BIGGER_OR_EQUAL;
        case "is" -> OperatorType.EQUAL;
        case "=" -> OperatorType.EQUAL;
        case "<>" -> OperatorType.NOT_EQUAL; // TODO Check
        case "<" -> OperatorType.LESS;
        case "<=" -> OperatorType.LESS_OR_EQUAL;
        default -> null;
      };

      String value = parts[2].split("\\s+")[0].replaceAll("[a-zA-Z]", "");

      Condition c = new Condition(activityName, parameterName, o, Integer.valueOf(value));
      conditions.add(c);
    }

    return conditions;
  }

  /**
   * Parses "A.attribute is value". The value is the whole rest of the condition and is looked up in the
   * attribute's table of declared values, so any string is accepted.
   */
  private Condition parseCategoricalCondition(String activityName, String parameterName, Attribute attribute, String[] parts) {
    String operator = parts.length > 1 ? parts[1] : "";
    String value = parts.length > 2 ? parts[2].strip() : "";

    if (!operator.equals("is") || value.isEmpty()) {
      throw new InvalidConditionException("'" + String.join(" ", parts) + "': categorical attribute '" + attribute.getName()
        + "' only supports 'is <value>'.");
    }

    Integer code = attribute.getDeclaredCode(value);
    if (code == null) {
      if (value.startsWith("not ")) {
        throw new InvalidConditionException("'" + String.join(" ", parts) + "': 'is not' is not supported yet.");
      }
      throw new InvalidConditionException("'" + value + "' is not a declared value of attribute '" + attribute.getName()
        + "'. Declared values: " + attribute.getDeclaredLabels() + ".");
    }
    return new Condition(activityName, parameterName, OperatorType.EQUAL, code);
  }


  //Section: Setting up the constraint and the condition lists
  /**
   * Checks that every condition refers to an attribute of the right type, then parses the conditions.
   * @return false if a condition does not match its attribute; the constraint should then be dropped.
   * @throws InvalidConditionException if a condition cannot be encoded, e.g. an undeclared categorical value.
   */
  public boolean assignConditionsToAttributes(Map<String, Activity> activities) {
    Activity activator = activities.get(activationActivity);
    Activity target = activities.get(targetActivity);
    boolean valid = assignToAttribute(activator, activationConditionString, activationConditionsList, "activation") &&
    assignToAttribute(target, targetConditionString, targetConditionsList, "target");
    if (!valid) return false;

    this.activationConditionsList = this.parseConditionList(activationActivity, activator, rawActivationCondition);
    this.targetConditionsList = this.parseConditionList(targetActivity, target, rawTargetCondition);
    return true;
  }
  
  private void addConditionToList(String condition, ArrayList<String> list, String flag) {
    if (condition.contains("!=")) {
      String combinedCondition = addNotEqualCondition(condition, list);
      updateConditionString(condition, combinedCondition, flag);
    } else {
      list.add(condition);
    }
  }
  
  
  //Section: Evaluation and addition of not equal condition
  private String addNotEqualCondition(String condition, ArrayList<String> list) {
    String conditionLeft = condition.replace("!=", "<");
    String conditionRight = condition.replace("!=", ">");
    list.add(conditionLeft);
    list.add(conditionRight);
    return "(" + conditionLeft + " or " + conditionRight + ")";
  }
  
  private void updateConditionString(String oldString, String newString, String flag) {
    if (flag.equals("activation")) {
      activationConditionString = activationConditionString.toLowerCase().replace(oldString, newString);
    } else {
      targetConditionString = targetConditionString.replace(oldString, newString);
    }
  }
  
  
  //Section: Validation of each condition
  private boolean assignToAttribute(Activity activity, String conditionString, ArrayList<Condition> conditionList, String flag) {
    ArrayList<String> subConditionsStringsList = createConditionsStringsList(conditionString, flag);
    for (String subConditionString : subConditionsStringsList) {
      if (!subConditionString.isBlank() && !validateAttribute(activity, subConditionString, conditionList, flag)) {
        return false;
      }
    }
    return true;
  }
  
  private ArrayList<String> createConditionsStringsList(String conditionString, String flag) {
    ArrayList<String> stringsList = new ArrayList<>();
    if (conditionString != null) {
      String[] conditionStrings = conditionString.replaceAll("[)(]", "").toLowerCase().split(" and | or ");
      for (String subCondition : conditionStrings) {
        addConditionToList(subCondition, stringsList, flag);
      }
    }
    return stringsList;
  }
  
  private boolean validateAttribute(Activity activity, String subConditionString, ArrayList<Condition> conditionList, String flag) {
    Attribute attribute = activity.getAttribute(subConditionString.split("[. ]")[1]);
    if (attribute != null && conditionMatchesType(attribute.getType(), subConditionString)) {
      // validateCondition(attribute, subConditionString, conditionList, flag);
      return true;
    } else {
      return false;
    }
  }
  
  private boolean conditionMatchesType(String type, String conditionString) {
    return ((type.equals("integer") || type.equals("float")) && Arrays.stream(new String[]{"=","<",">"}).anyMatch(conditionString::contains)) ||
    (type.equals("enum") && Arrays.stream(new String[]{" is "," in "}).anyMatch(conditionString::contains));
  }

  public String getActivation() {
    return this.activationActivity;
  }
  public String getTarget() {
    return this.targetActivity;
  }
  public List<Condition> getActivationConditions() {
    return this.activationConditionsList;
  }
  public List<Condition> getTargetConditions() {
    return this.targetConditionsList;
  }
  
  @Override
  public String toString() {
    return "[template=" + template + ", activationActivity=" + activationActivity + ", activationCondition=" + activationConditionString
    + ", targetActivity=" + targetActivity + ", targetCondition=" + targetConditionString + "]";
  }
  
  public DeclareTemplate getTemplate() {
    return template;
  }
}