package model;

import java.util.*;

import Automaton.Pair;

public class DeclareModel {
  
  public final HashMap<String, Activity> activities;
  private final ArrayList<DeclareConstraint> declareConstraints;
  private Map<Pair<Activity, CostEnum>, Integer> costs;
  public ArrayList<String> params;
  private final Map<String, Attribute> attributes;

  public DeclareModel(Map<String, ArrayList<String[]>> parsedLines) {
    this.activities = addActivities(parsedLines.get("activityLines")); // ok
    this.params = new ArrayList<>();
    this.attributes = bindAttributes(parsedLines.get("bindingLines"));
    initializeAttributes(parsedLines.get("intAttributeLines"), parsedLines.get("floatAttributeLines"), parsedLines.get("enumAttributeLines"), attributes);
    this.declareConstraints = addConstraints(parsedLines.get("binaryConstraintLines"), parsedLines.get("unaryConstraintLines"));
  }
  
  
  //Section: Evaluation of each Activity and their Attribute bindings
  private HashMap<String, Activity> addActivities(ArrayList<String[]> activityLines) {
    HashMap<String, Activity> newActivities = new HashMap<>();
    for (String[] line : activityLines) {
      newActivities.put(line[0], new Activity(line[0]));
    }
    return newActivities;
  }
  
  private Map<String, Attribute> bindAttributes(ArrayList<String[]> bindingLines) {
    Map<String, Attribute> overAllAttributes = new HashMap<>();
    for (String[] line : bindingLines) {
      for (String activityName : extractList(line[0])) {
        Activity involvedActivity = activities.get(activityName);
        if (involvedActivity != null) {
          bindAttributesToActivity(involvedActivity, extractList(line[1]), overAllAttributes);
        } else {
          System.out.println("Activity " + activityName + " not found");
        }
      }
    }
    return overAllAttributes;
  }
  
  private void bindAttributesToActivity(Activity activity, String[] attributeNames, Map<String, Attribute> attributes) {
    for (String name : attributeNames) {
      if (!this.params.contains(name)){
          this.params.add(name);
      }
      Attribute existentAttribute = attributes.get(name);
      if (existentAttribute != null) {
        activity.addAttribute(existentAttribute);

      } else {
        Attribute newAttribute = new Attribute(name);
        activity.addAttribute(newAttribute);
        attributes.put(name, newAttribute);
      }
    }
  }

  // SECTION - Costs
  /**
   * Assigns costs to the respective operations
   * @param costsList 
   */
  public void assignCosts(List<String[]> costsList) {
    Activity a;
    Integer[] costsArray = new Integer[4];

    this.costs = new HashMap<>();
    Set<Activity> seenActivities = new HashSet<>();

    for (String[] costs : costsList) {
      a = this.activities.get(costs[0]);
      if (a == null) {
        throw new Error("Activity not found! What I parsed: " + costs[0]);
      }
      seenActivities.add(a);
      for (int i = 1; i < costs.length; i++) {
        costsArray[i-1] = Integer.valueOf(costs[i]);
      }
      this.costs.put(new Pair<Activity, CostEnum>(a, CostEnum.CHANGE), costsArray[0]);
      this.costs.put(new Pair<Activity, CostEnum>(a, CostEnum.ADD), costsArray[1]);
      this.costs.put(new Pair<Activity, CostEnum>(a, CostEnum.SET), costsArray[2]);
      this.costs.put(new Pair<Activity, CostEnum>(a, CostEnum.DELETE), costsArray[3]);
    }

    // TODO Implement handling of missing activities
    // Set<Activity> undefinedActivities = new HashSet<>();
  }

  //Section: Initialization of each attribute and finally removing missing initializations
  /**
   * Assigns each of the parsed attriutes to their activities.
   * @param integers
   * @param floats
   * @param enums
   * @param attributes
   */
  private void initializeAttributes(ArrayList<String[]> integers, ArrayList<String[]> floats, ArrayList<String[]> enums, Map<String, Attribute> attributes) {
    initializeNumericAttributes("integer", integers, attributes);
    initializeNumericAttributes("float", floats, attributes);
    initializeEnumAttributes(enums, attributes);
    removeNotInitAttributes();
  }
  
  private void initializeNumericAttributes(String type, ArrayList<String[]> attributeLines, Map<String, Attribute> attributesMap) {
    for (String[] line : attributeLines) {
      for (String attributeName : extractList(line[0])) {
        Attribute attribute = attributesMap.get(attributeName);
        if (attribute != null && attribute.getType() == null) {
          attribute.setNumericAttribute(type, Double.parseDouble(line[1]), Double.parseDouble(line[2]));
        }
      }
    }
  }
  
  private void initializeEnumAttributes(ArrayList<String[]> attributeLines, Map<String, Attribute> attributesMap) {
    for (String[] line : attributeLines) {
      for (String attributeName : extractList(line[0])) {
        Attribute attribute = attributesMap.get(attributeName);
        if (attribute != null && attribute.getType() == null) {
          String[] values = Arrays.stream(extractList(line[1])).filter(v -> !v.isEmpty()).toArray(String[]::new);
          attribute.setEnumAttribute(values);
        } else {
          System.out.println("Attribute " + attributeName + " not found");
        }
      }
    }
  }
  
  /**
   * @param subString list written all as string
   * @return Array of parsed list
   */
  private String[] extractList(String subString) {
    // Trim each item instead of deleting all spaces: categorical values may contain spaces ("very high").
    return Arrays.stream(subString.split(",")).map(String::strip).toArray(String[]::new);
  }
  
  /**
   * Cleanup
   */
  private void removeNotInitAttributes() {
    for (Map.Entry<String, Activity> activity : activities.entrySet()) {
      activity.getValue().getAttributes().removeIf(attribute -> attribute.getType() == null);
    }
  }
  
  
  //Section: Evaluation of each Constraint
  private ArrayList<DeclareConstraint> addConstraints(ArrayList<String[]> binaryConstraints, ArrayList<String[]> unaryConstraints) {
    ArrayList<DeclareConstraint> newConstraints = new ArrayList<>();
    addUnaryConstraints(newConstraints, unaryConstraints);
    addBinaryConstraints(newConstraints, binaryConstraints);
    return newConstraints;
  }
  
  private void addUnaryConstraints(ArrayList<DeclareConstraint> constraints, ArrayList<String[]> unaryConstraints) {
    for (String[] line : unaryConstraints) {
      addIfValid(constraints, constructUnaryConstraint(line));
    }
  }

  private void addBinaryConstraints(ArrayList<DeclareConstraint> constraints, ArrayList<String[]> binaryConstraints) {
    for (String[] line : binaryConstraints) {
      addIfValid(constraints, constructBinaryConstraint(line));
    }
  }

  private void addIfValid(ArrayList<DeclareConstraint> constraints, DeclareConstraint constraint) {
    if (constraint == null) return;
    try {
      if (constraint.assignConditionsToAttributes(activities)) {
        constraints.add(constraint);
      }
    } catch (InvalidConditionException e) {
      System.out.println("Skipping constraint " + constraint + ": " + e.getMessage());
    }
  }
  
  private DeclareConstraint constructUnaryConstraint(String[] constraintTokens) {
    DeclareTemplate template = DeclareTemplate.getByTemplateName(constraintTokens[0]);
    String activity = constraintTokens[1];
    if (template != null && activities.get(activity) != null) {
      String activationCondition = blankToNull(constraintTokens[2]);
      return new DeclareConstraint(template, activity, activationCondition, null,null);
    }
    return null;
  }

  /**
   * A missing or empty condition field means "no condition", which the constraint represents as null.
   */
  private static String blankToNull(String condition) {
    return (condition == null || condition.isBlank()) ? null : condition;
  }
  
  private DeclareConstraint constructBinaryConstraint(String[] constraintTokens) {
    DeclareTemplate template = DeclareTemplate.getByTemplateName(constraintTokens[0]);
    String activationActivity, targetActivity;
    
    if (template != null) {
      if (template.getReverseActivationTarget()) {
        targetActivity = constraintTokens[1];
        activationActivity = constraintTokens[2];
      } else {
        activationActivity = constraintTokens[1];
        targetActivity = constraintTokens[2];
      }
      
      if (activities.get(targetActivity) != null && activities.get(activationActivity) != null) {
        String activationCondition = blankToNull(constraintTokens[3]);
        String targetCondition = blankToNull(constraintTokens[4]);
        return new DeclareConstraint(template, activationActivity, activationCondition, targetActivity, targetCondition);
      }
    }
    return null;
  }
  
  
  //Section: Utils
  @Override
  public String toString() {
    StringBuilder builder = new StringBuilder("This model contains " + activities.size() + " activities:\n\n");
    for (Map.Entry<String, Activity> activity : activities.entrySet()) {
      builder.append(activity).append("\n");
    }
    builder.append("This model contains following constraints:\n");
    for (DeclareConstraint constraint : declareConstraints) {
      builder.append(constraint).append("\n");
    }
    return builder.toString();
  }
  
  public HashMap<String, Activity> getActivities() {
    return activities;
  }
  
  public ArrayList<DeclareConstraint> getDeclareConstraints()  {
    return declareConstraints;
  }

  /**
   * @return the typed attributes of the model, by name.
   */
  public Map<String, Attribute> getAttributes() {
    Map<String, Attribute> typed = new LinkedHashMap<>();
    attributes.forEach((name, attribute) -> {
      if (attribute.getType() != null) typed.put(name, attribute);
    });
    return typed;
  }

  public Attribute getAttribute(String name) {
    Attribute attribute = attributes.get(name);
    return (attribute != null && attribute.getType() != null) ? attribute : null;
  }

  /**
   * Converts an attribute value read from the event log into the number written to the PDDL problem.
   * Categorical values are looked up in the attribute's table; anything else is used as a number.
   */
  public String toPddlValue(String attributeName, String rawValue) {
    Attribute attribute = getAttribute(attributeName);
    if (attribute != null && attribute.isCategorical()) {
      return String.valueOf(attribute.encodeObserved(rawValue));
    }
    return rawValue.replaceAll("[a-zA-Z]", ""); // Remove chars, use as if numbers
  }

  // Costs
  public Map<Pair<Activity, CostEnum>, Integer> getCosts() {
    return this.costs;
  }
}