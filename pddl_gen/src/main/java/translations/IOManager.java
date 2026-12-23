package translations;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileWriter;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Scanner;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.deckfour.xes.in.XesXmlParser;
import org.deckfour.xes.model.XLog;
import org.processmining.datapetrinets.io.DPNIOException;
import org.processmining.ltl2automaton.plugins.automaton.Automaton;
import org.processmining.ltl2automaton.plugins.automaton.DOTExporter;

import Automaton.VariableSubstitution;
import log.LogFile;
import model.DataPetriNet;
import model.DeclareModel;
import model.MixedModel;

public class IOManager {
  
  private static IOManager ioManager;
  private static final Pattern SUBSTITUTION_LINE = Pattern.compile("^(.+?)\\s+(\\S+)\\s+(\\S+)$");
  private String projectPrefix = "";
  private String resourcesFolder;
  private String inputFolder;
  private String outputFolder;
  private String pddlFolder;
  //private String alignmentFolder = outputFolder + "alignments" + File.separator;
  
  private IOManager() {
    this.setPaths();
  }

  public static IOManager getInstance() {
    if (ioManager == null) {
      ioManager = new IOManager();
    }
    return ioManager;
  }

  private void setPaths() {
    this.resourcesFolder = this.projectPrefix + "src" + File.separator + "main" + File.separator + "resources" + File.separator;
    this.inputFolder = resourcesFolder + "input" + File.separator;
    this.outputFolder = resourcesFolder + "output" + File.separator;
    this.pddlFolder = outputFolder + "pddl" + File.separator;

    // Create folders if these don't exist.
    File inputDir = new File(inputFolder);
    if (!inputDir.exists()) {
      inputDir.mkdirs();
    }
    File outputDir = new File(outputFolder);
    if (!outputDir.exists()) {
      outputDir.mkdirs();
    }
    File pddlDir = new File(pddlFolder);
    if (!pddlDir.exists()) {
      pddlDir.mkdirs();
    }
  }

  public void setProjectPrefix(String projectPrefix) {
    this.projectPrefix = projectPrefix + File.separator;
    this.setPaths();
  }
  
  //Section: Reading declare model
  public DeclareModel readDeclareModel(String modelFileName) {
    File declareFile = new File(inputFolder + modelFileName);
    HashMap<String, ArrayList<String[]>> parsedLines = readFile(declareFile);
    return new DeclareModel(parsedLines);
  }
  
  private HashMap<String, ArrayList<String[]>> readFile(File declareFile) {
    HashMap<String, ArrayList<String[]>> lines = initializeSortingMap();
    Pattern[] declarePatterns = getCompiledPatterns();
    try (Scanner scanner = new Scanner(declareFile, StandardCharsets.UTF_8)) {
      while (scanner.hasNextLine()) {
        String line = scanner.nextLine();
        addToMap(line, lines, declarePatterns);
      }
    } catch (IOException e) {
      System.err.println(declareFile.getAbsolutePath());
      System.out.println("Error reading the declare file");
    }
    return lines;
  }

  public Map<String, Integer> readVariableAssignments(String fileName) {
    HashMap<String, Integer> map = new HashMap<>();
    File variablesFile = new File(this.inputFolder + fileName);

    try (Scanner scanner = new Scanner(variablesFile, StandardCharsets.UTF_8)) {
      while (scanner.hasNextLine()) {

        String line = scanner.nextLine();
        if (line.isEmpty()) continue;

        String[] read = line.split(" ");
        if (read.length != 2) {
          throw new Error("Parsing error!");
        }

        map.put(read[0], Integer.valueOf(read[1]));
      }
    } catch (IOException e) {
      System.err.println(e);
    }

    return map;
  }
  public Set<VariableSubstitution> readVariablesSubstitutions(String fileName) {
    HashSet<VariableSubstitution> set = new HashSet<>();

    File assignmentFile = new File(this.inputFolder + fileName);
    try (Scanner scanner = new Scanner(assignmentFile, StandardCharsets.UTF_8)) {
      while (scanner.hasNextLine()) {

        String line = scanner.nextLine().strip();
        if (line.isEmpty()) continue;

        // <value> <activity> <attribute>. Activity and attribute names contain no spaces, but a categorical
        // value may ("very high"), so the value is everything before the last two tokens.
        Matcher m = SUBSTITUTION_LINE.matcher(line);
        if (!m.matches()) {
          throw new Error("Parsing error in " + fileName + ": '" + line + "'. Expected <value> <activity> <attribute>.");
        }

        VariableSubstitution va = new VariableSubstitution();
        va.variableName = m.group(1);
        va.activityName = m.group(2);
        va.categoryName = m.group(3);

        set.add(va);
      }
    } catch (IOException e) {
      System.err.println(e);
    }
    
    return set;
  }
  
  private HashMap<String, ArrayList<String[]>> initializeSortingMap() {
    HashMap<String, ArrayList<String[]>> lines = new HashMap<>();
    String[] lineDefinitions = {"activityLines", "bindingLines", "intAttributeLines", "floatAttributeLines", "enumAttributeLines", "unaryConstraintLines", "binaryConstraintLines"};
    for (String container : lineDefinitions) {
      lines.put(container, new ArrayList<>());
    }
    return lines;
  }
  
  private Pattern[] getCompiledPatterns() {
    Pattern activityPattern = Pattern.compile("^\\s*activity\\s+([a-zA-Z]+[a-zA-Z\\d]*)\\s*$");
    Pattern bindingPattern = Pattern.compile("^\\s*bind\\s+([a-zA-Z]+[a-zA-Z\\d]*(,\\s+[a-zA-Z]+[a-zA-Z\\d]*)*)\\s*:\\s+([a-zA-Z]+[a-zA-Z\\d]*(,\\s+[a-zA-Z]+[a-zA-Z\\d]*)*)\\s*$");
    
    Pattern intPattern = Pattern.compile("^\\s*([a-zA-Z]+[a-zA-Z\\d]*(,\\s+[a-zA-Z]+[a-zA-Z\\d]*)*)\\s*:\\s+integer\\s+between\\s+(-?\\d+)\\s+and\\s+(-?\\d+)\\s*$");
    Pattern floatPattern = Pattern.compile("^\\s*([a-zA-Z]+[a-zA-Z\\d]*(,\\s+[a-zA-Z]+[a-zA-Z\\d]*)*)\\s*:\\s+float\\s+between\\s+(-?\\d+\\.?\\d*)\\s+and\\s+(-?\\d+\\.?\\d*)\\s*$");
    // Categorical values may be any text except ',' and '|'. Lines starting with "integer between" or
    // "float between" are numeric declarations, never value lists.
    Pattern enumPattern = Pattern.compile("^\\s*([a-zA-Z]+[a-zA-Z\\d]*(,\\s+[a-zA-Z]+[a-zA-Z\\d]*)*)\\s*:\\s+(?!(?:integer|float)\\s+between\\s)([^,|]+(,[^,|]+)*)$");

    // The condition fields after "]" are optional: the last group captures them (from the first '|') or is null.
    // splitConditionFields separates them; each condition is checked by the condition patterns below.
    Pattern unaryPattern = Pattern.compile("^([A-Za-z\\d]+)\\[([a-zA-Z]+[a-zA-Z\\d]*)]\\s*(\\|.*)?$");
    Pattern binaryPattern = Pattern.compile("^([A-Za-z\\d -]+)\\[([a-zA-Z]+[a-zA-Z\\d]*),\\s*([a-zA-Z]+[a-zA-Z\\d]*)]\\s*(\\|.*)?$");

    Pattern numericConditionPattern = Pattern.compile("^\\s*[atAT].[a-zA-Z]+[a-zA-Z\\d]*\\s+(>=|<=|>|<|=|!=)\\s+-?\\d+.?\\d*\\s*$");
    Pattern enumConditionPattern = Pattern.compile("^\\s*[atAT].[a-zA-Z]+[a-zA-Z\\d]*\\s+is\\s+\\S.*$");
    Pattern listConditionPattern = Pattern.compile("^\\s*[atAT].[a-zA-Z]+[a-zA-Z\\d]*\\s+(not in|in)\\s+[^,]*\\S[^,]*(,[^,]*\\S[^,]*)*$");
    
    /*Pattern numericConditionPattern = Pattern.compile("^\\s{0,1}[atAT].[a-zA-Z]+[a-zA-Z\\d]*\\s+(>=|<=|>|<|=|!=)\\s+-?\\d+.?\\d*\\s{0,1}$");
    Pattern enumConditionPattern = Pattern.compile("^\\s{0,1}[atAT].[a-zA-Z]+[a-zA-Z\\d]*\\s+(is not|is)\\s+[a-zA-Z]+[a-zA-Z\\d]*\\s{0,1}$*");
    Pattern listConditionPattern = Pattern.compile("^\\s{0,1}[atAT].[a-zA-Z]+[a-zA-Z\\d]*\\s+(not in|in)\\s+[a-zA-Z]+[a-zA-Z\\d]*(,\\s+[a-zA-Z]+[a-zA-Z\\d]*)*\\s{0,1}$");*/
    return new Pattern[] {
      activityPattern, 
      bindingPattern, 
      intPattern, 
      floatPattern, 
      enumPattern, 
      unaryPattern, 
      binaryPattern,
      numericConditionPattern, 
      enumConditionPattern, 
      listConditionPattern
    };
  }
    
    
  //Section: Lines validation and addition
  private void addToMap(String line, HashMap<String, ArrayList<String[]>> lines, Pattern[] patterns) {
    Matcher activityMatcher = patterns[0].matcher(line);
    Matcher bindingMatcher = patterns[1].matcher(line);
    Matcher intMatcher = patterns[2].matcher(line);
    Matcher floatMatcher = patterns[3].matcher(line);
    Matcher enumMatcher = patterns[4].matcher(line);
    Matcher unaryMatcher = patterns[5].matcher(line);
    Matcher binaryMatcher = patterns[6].matcher(line);
    
    if (activityMatcher.find()) {
      lines.get("activityLines").add(new String[] {activityMatcher.group(1)});
    } else if (bindingMatcher.find()) {
      lines.get("bindingLines").add(tokenizeBinding(bindingMatcher));
    } else if (floatMatcher.find()) {
      lines.get("floatAttributeLines").add(tokenizeNumericAttribute(floatMatcher));
    } else if (intMatcher.find()) {
      lines.get("intAttributeLines").add(tokenizeNumericAttribute(intMatcher));
    } else if (enumMatcher.find()) { // After integer/float: its value pattern would also match their lines
      lines.get("enumAttributeLines").add(tokenizeEnumAttribute(enumMatcher));
    } else if (binaryMatcher.find()) {
      String[] fields = splitConditionFields(binaryMatcher.group(4), 2, line);
      if (fields == null) {
        // Message already printed
      } else if (isConditionValid(fields[0], patterns) && isConditionValid(fields[1], patterns)) {
        lines.get("binaryConstraintLines").add(tokenizeBinaryConstraint(binaryMatcher, fields));
      } else {
        System.out.println("Error parsing condition: " + fields[0] + " or " + fields[1]);
      }
    } else if (unaryMatcher.find()) {
      String[] fields = splitConditionFields(unaryMatcher.group(3), 1, line);
      if (fields == null) {
        // Message already printed
      } else if (isConditionValid(fields[0], patterns)) {
        lines.get("unaryConstraintLines").add(tokenizeUnaryConstraint(unaryMatcher, fields));
      } else {
        System.out.println("Error parsing condition: " + fields[0]);
      }
    } else {
      System.out.println("Error parsing line: " + line);
    }
  }
  
  
  //Section: Tokenization of valid lines
  private String[] tokenizeBinding(Matcher matcher) {
    return new String[] {matcher.group(1), matcher.group(3)};
  }
  
  private String[] tokenizeEnumAttribute(Matcher matcher) {
    return new String[] {matcher.group(1), matcher.group(3)};
  }
  
  private String[] tokenizeNumericAttribute(Matcher matcher) {
    return new String[] {matcher.group(1), matcher.group(3), matcher.group(4)};
  }
  
  private String[] tokenizeUnaryConstraint(Matcher matcher, String[] fields) {
    return new String[] {matcher.group(1), matcher.group(2), fields[0]};
  }

  private String[] tokenizeBinaryConstraint(Matcher matcher, String[] fields) {
    return new String[] {matcher.group(1), matcher.group(2), matcher.group(3), fields[0], fields[1]};
  }

  /**
   * Splits the part of a constraint line after "]" into condition fields. Fields are optional: a line may end
   * after "]" or after any field, and an empty field means "no condition". So "Existence[A]", "Existence[A] | |"
   * and "Existence[A] |A.x > 5 |" are all valid. Fields beyond the supported ones (activation, and target for
   * binary templates) may only be empty, e.g. Declare's time condition slot.
   * @param rest the text from the first '|' on, or null if the line ends after "]"
   * @param count the number of supported condition fields
   * @return the stripped condition fields (null where missing or empty), or null if the line is invalid
   */
  private String[] splitConditionFields(String rest, int count, String line) {
    String[] fields = new String[count];
    if (rest == null) return fields;

    String[] parts = rest.split("\\|", -1); // parts[0] is the empty text before the first '|'
    for (int i = 1; i < parts.length; i++) {
      String field = parts[i].strip();
      if (i <= count) {
        fields[i - 1] = field.isEmpty() ? null : field;
      } else if (!field.isEmpty()) {
        System.out.println("Error parsing line: " + line + " (unsupported field '" + field
          + "': only activation" + (count == 2 ? " and target conditions are" : " conditions are") + " supported)");
        return null;
      }
    }
    return fields;
  }
  
  
  //Section: Condition syntax validation
  private boolean isConditionValid(String condition, Pattern[] patterns) {
    if (condition != null && !condition.isBlank()) {
      String conditionToCheck = condition.replaceAll("[)(]", "");
      String[] singleConditions = conditionToCheck.split(" and | or | AND | OR ");
      for (String subCondition : singleConditions) {
        if (!isSubConditionValid(subCondition, patterns)) {
          return false;
        }
      }
      return true;
    }
    return true;
  }
  
  private boolean isSubConditionValid(String condition, Pattern[] patterns) {
    Matcher numericMatcher = patterns[7].matcher(condition);
    Matcher enumMatcher = patterns[8].matcher(condition);
    Matcher listMatcher = patterns[9].matcher(condition);
    return numericMatcher.find() || enumMatcher.find() || listMatcher.find();
  }
  
   
  //Section: Exporting model
  public void exportModel(DeclareModel model) {
    try (FileWriter fileWriter = new FileWriter(outputFolder + "model.txt")) {
      fileWriter.write(model.toString());
    } catch (IOException e) {
      System.out.println("Error creating the model file");
    }
  }
  
  
  //Section: Reading log file
  public LogFile readLog(String logFileName, MixedModel myMixedModel) {
    File logFile = new File(inputFolder + logFileName);
    XLog xlog = null;
    XesXmlParser parser = new XesXmlParser();
    if (parser.canParse(logFile)) {
      try {
        xlog = parser.parse(logFile).get(0);
      } catch (Exception e) {
        System.out.println("Error reading the log file");
      }
    }
    //return new LogFile(xlog, myMixedModel.declareModel);
    return new LogFile(xlog, myMixedModel);
  }

  
  public LogFile readDeclareLog(String logFileName, DeclareModel model) {
    File logFile = new File(inputFolder + logFileName);
    XLog xlog = null;
    XesXmlParser parser = new XesXmlParser();
    if (parser.canParse(logFile)) {
      try {
        xlog = parser.parse(logFile).get(0);
      } catch (Exception e) {
        System.out.println("Error reading the log file");
      }
    }
    return new LogFile(xlog, model);
  }
  
  
  //Section: Exporting log file
  public void exportLog(LogFile log) {
    try (FileWriter fileWriter = new FileWriter(outputFolder + "log.txt")) {
      fileWriter.write(log.toString());
    } catch (IOException e) {
      System.out.println("Error creating the model file");
    }
  }
  
  
  //Section: Exporting PDDL files
  public void exportProblemPDDL(String pddlContent, int traceNr) {
    try (FileWriter fileWriter = new FileWriter(pddlFolder + "problem" + traceNr + ".pddl")) {
      fileWriter.write(pddlContent);
    } catch (IOException e) {
      e.printStackTrace();
      System.out.println("Error creating the problem pddl");
    }
  }
  
  /**
   * Writes the categorical lookup tables next to the problem files, so that results can be decoded.
   */
  public void exportCategoricalMapping(String mappingTable) {
    try (FileWriter fileWriter = new FileWriter(pddlFolder + "categorical_mapping.tsv", StandardCharsets.UTF_8)) {
      fileWriter.write(mappingTable);
    } catch (IOException e) {
      System.out.println("Error creating the categorical mapping file. \n" + e);
    }
  }

  public void exportDomainPDDL(String pddlContent) {
    try (FileWriter fileWriter = new FileWriter(pddlFolder + "domain.pddl")) {
      fileWriter.write(pddlContent);
    } catch (IOException e) {
      System.out.println("Error creating the domain pddl");
    }
  }
  
  
  //Section: Reading cost model
  public ArrayList<String[]> readCostModel(String costsFileName) {
    File costModel = new File(inputFolder + costsFileName);
    ArrayList<String[]> costsList = new ArrayList<>();

    try (Scanner scanner = new Scanner(costModel)) {
      while (scanner.hasNextLine()) {
        costsList.add(scanner.nextLine().split(" "));
      }
    } catch (IOException e) {
      System.out.println("Error reading the cost model");
    }
    return costsList;
  }
  
  public void exportEquivalenceClasses(HashMap<String, ArrayList<String>> classes) {
    StringBuilder builder = new StringBuilder();
    for (Map.Entry<String, ArrayList<String>> eqClass : classes.entrySet()) {
      builder.append(eqClass.getKey()).append(" ");
      for (String classPart : eqClass.getValue()) {
        builder.append(classPart).append(" ");
      }
      builder.append("\\n");
    }
    
    try (FileWriter fileWriter = new FileWriter(outputFolder + "equivalenceClasses.txt")) {
      fileWriter.write(builder.toString());
    } catch (IOException e) {
      System.out.println("Error creating the model file");
    }
  }
  
  public void exportToDot(Automaton automaton) throws IOException {
    DOTExporter.exportToDot(automaton, "MyAutomata", new FileWriter(outputFolder + File.separator + "automaton.dot"));
  }

    //Section: Reading declare model
    public DataPetriNet readDataPetriNet(String modelFileName) throws FileNotFoundException, NoSuchMethodException, SecurityException, IllegalAccessException, InvocationTargetException, DPNIOException {
      File dpnFilepath = new File(inputFolder + modelFileName);


      String dpnFile = dpnFilepath.getAbsolutePath();
      return new DataPetriNet(dpnFile);
    }
  
  public void exportActivityMapping(String activityMapping, String modelName) {
    try (FileWriter fileWriter = new FileWriter(outputFolder + "activityMapping_" + modelName + ".txt")) {
      fileWriter.write(activityMapping);
    } catch (IOException e) {
      System.out.println("Error creating the activityMapping file. \n" + e.toString());
    }
  }

}