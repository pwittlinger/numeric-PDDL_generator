package translations;

import java.util.*;

import Automaton.VariableSubstitution;
import model.Attribute;
import model.DeclareModel;

/**
 * Connects the categorical lookup tables of a DECLARE model to the variable files and to the decoding of results.
 *
 * In the variable substitutions file, a line for a categorical attribute names a value of that attribute
 * ("high ActivityA risk"). Each such value becomes a PDDL object "cv_<attribute>_<code>" whose variable_value is
 * the value's code, so the numbers always match the codes used in conditions and in the trace.
 */
public final class CategoricalVariables {

  public static final String MAPPING_HEADER = "attribute\tcode\tlabel\tvalue_name\tdeclared";

  private CategoricalVariables() {}

  public record Resolved(Map<String, Integer> assignments, Set<VariableSubstitution> substitutions) {}

  /**
   * @return the PDDL object that stands for a categorical value.
   */
  public static String valueName(Attribute attribute, int code) {
    return "cv_" + attribute.getName() + "_" + code;
  }

  /**
   * Rewrites the substitutions of categorical attributes to the generated value objects and adds their codes to
   * the variable values. Entries of the variable values file that name a declared categorical value, and are not
   * used by a numeric substitution, are dropped: categorical numbers come from the model, not from that file.
   */
  public static Resolved resolve(DeclareModel model, Map<String, Integer> assignments, Set<VariableSubstitution> substitutions) {
    Map<String, Integer> resolvedAssignments = new HashMap<>(assignments);
    Set<VariableSubstitution> resolvedSubstitutions = new LinkedHashSet<>();
    Set<String> numericNames = new HashSet<>();

    for (VariableSubstitution sub : substitutions) {
      Attribute attribute = model.getAttribute(sub.categoryName);
      if (attribute == null || !attribute.isCategorical()) {
        resolvedSubstitutions.add(sub);
        numericNames.add(sub.variableName);
        continue;
      }

      Integer code = attribute.getDeclaredCode(sub.variableName);
      if (code == null) {
        System.out.println("Warning: skipping substitution '" + sub.variableName + " " + sub.activityName + " " + sub.categoryName
          + "': '" + sub.variableName + "' is not a declared value of attribute '" + attribute.getName()
          + "'. Declared values: " + attribute.getDeclaredLabels() + ".");
        continue;
      }

      String name = valueName(attribute, code);
      if (assignments.containsKey(name)) {
        throw new Error("The variable values file defines '" + name + "', which is reserved for categorical value '"
          + sub.variableName + "' of attribute '" + attribute.getName() + "'. Rename it.");
      }
      resolvedAssignments.put(name, code);

      VariableSubstitution resolved = new VariableSubstitution();
      resolved.variableName = name;
      resolved.activityName = sub.activityName;
      resolved.categoryName = sub.categoryName;
      resolvedSubstitutions.add(resolved);
    }

    List<String> ignored = new ArrayList<>();
    for (String name : assignments.keySet()) {
      if (!numericNames.contains(name) && isDeclaredCategoricalValue(model, name)) {
        resolvedAssignments.remove(name);
        ignored.add(name);
      }
    }
    if (!ignored.isEmpty()) {
      Collections.sort(ignored);
      System.out.println("Ignoring variable values " + ignored + ": categorical values are encoded from the DECLARE model.");
    }

    return new Resolved(resolvedAssignments, resolvedSubstitutions);
  }

  private static boolean isDeclaredCategoricalValue(DeclareModel model, String label) {
    for (Attribute attribute : model.getAttributes().values()) {
      if (attribute.isCategorical() && attribute.getDeclaredCode(label) != null) return true;
    }
    return false;
  }

  /**
   * Builds the lookup tables of all categorical attributes as tab-separated text, one row per code: declared
   * values first, then values that only occurred in the log. Call it after the problems have been generated,
   * so those log values are included. Tabs, line breaks and backslashes in values are escaped (\t, \n, \r, \\).
   */
  public static String mappingTable(DeclareModel model) {
    StringBuilder b = new StringBuilder(MAPPING_HEADER).append("\n");
    for (Attribute attribute : model.getAttributes().values()) {
      if (!attribute.isCategorical()) continue;
      List<String> labels = attribute.getLabels();
      for (int code = 0; code < labels.size(); code++) {
        boolean declared = attribute.isDeclaredCode(code);
        b.append(attribute.getName()).append('\t')
          .append(code).append('\t')
          .append(escape(labels.get(code))).append('\t')
          .append(declared ? valueName(attribute, code) : "").append('\t')
          .append(declared).append('\n');
      }
    }
    return b.toString();
  }

  private static String escape(String value) {
    return value.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r");
  }
}
