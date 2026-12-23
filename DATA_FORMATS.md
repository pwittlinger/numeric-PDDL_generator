# Data formats: DECLARE models and data conditions

This document describes how to write DECLARE models (`.decl`) with data conditions for the generator, and the related files that carry data values: the event log and the two variable files. It describes the current code, including inputs that are accepted but handled incorrectly (see [section 5](#5-known-limitations)).

In the generated PDDL, all data is compared as numbers. Numeric attributes keep their values. Categorical values can be any text; each one is replaced by its position in the attribute's declared value list (its *code*), and the generator writes a lookup table so results can be translated back ([4.4](#44-categorical-mapping-file-categorical_mappingtsv)).

## 1. The DECLARE model file

Model files go in `pddl_gen/src/main/resources/input/declare/`. The parser reads the file line by line and sorts each line by its pattern, so the order of lines does not matter. A line that matches no pattern is skipped, and `Error parsing line: …` is printed.

A complete example:

```
activity ActivityG
activity ActivityP
activity ActivityF
activity ActivityO
bind ActivityG, ActivityP: amount
bind ActivityF, ActivityO: category
amount: integer between 0 and 100
category: c1, c2, c3
Response[ActivityG, ActivityP] |A.amount > 10 |T.amount < 10 |
Precedence[ActivityF, ActivityO] |A.category is c1 |T.category is c2 |
Existence[ActivityF] |A.category is c2 |
```

### 1.1 Activities

```
activity <ActivityName>
```

A name is a letter followed by letters or digits (`ActivityA`, `Task2`), with no spaces, underscores or hyphens. Every activity used in a `bind` or constraint line must be declared this way.

### 1.2 Binding attributes to activities

```
bind <Activity>[, <Activity>…]: <attribute>[, <attribute>…]
```

- A condition can only use an attribute that is bound to the activity it applies to.
- Each comma and the colon must be followed by at least one space: `bind A: x, y`, not `bind A:x,y`.
- Attribute names follow the same rule as activity names: a letter, then letters or digits.
- Attributes are global. The same name bound to several activities is one attribute with one type.

### 1.3 Attribute types

| Type | Line | Example |
|---|---|---|
| Integer | `<attr>[, <attr>…]: integer between <min> and <max>` | `amount: integer between 0 and 100` |
| Float | `<attr>[, <attr>…]: float between <min> and <max>` | `price: float between 0.5 and 99.9` |
| Categorical | `<attr>[, <attr>…]: <value>, <value>, …` | `risk: c1, c2, c3, high, low, very high` |

- Every bound attribute needs a type line. An attribute without one is removed, and every constraint that uses it is dropped without a message.
- If an attribute is declared twice, the first declaration wins.
- Bounds may be negative. Float bounds need a digit before the decimal point (`0.5`, not `.5`).
- There is no `string` type; declare string data as categorical (see [3.3](#33-string-variables)).

### 1.4 Constraint lines

```
<Template>[<Activity>] |<activation condition> |
<Template>[<Activity1>, <Activity2>] |<activation condition> |<target condition> |
```

- **Condition fields are optional.** A missing or empty field means "no condition". These lines are all valid and equivalent:

  ```
  Existence[A]
  Existence[A] | |
  Existence[A] ||
  Response[A, B]
  Response[A, B] | | |
  ```

  A line may also stop after the activation condition: `Response[A, B] |A.x > 5 |`. To give only a target condition, leave the activation field empty: `Response[A, B] | |T.y < 3 |`.
- **Extra fields must be empty.** A unary line supports one condition field and a binary line two. Further empty fields are ignored, so `Absence[A] |A.x < 20 | | |` is valid. A further field that is not empty, such as Declare's time condition (`|0,s`), makes the line rejected with a message.
- The line must start in the first column. Whitespace between `]` and the first `|` is optional.
- The first condition field always belongs to the **activation** and the second to the **target**. For templates whose activation is the second activity (marked ↩ below), the first field therefore refers to `Activity2`. In `Precedence[A, B] |…|…|`, the first condition applies to `B` and the second to `A`.
- A line with an unknown template name, or with an activity that was not declared, is skipped without a message.

Template names are case-sensitive:

| Kind | Templates |
|---|---|
| Unary | `Absence`, `Absence2`, `Absence3`, `Existence`, `Existence2`, `Existence3`, `Exactly1`, `Exactly2`, `Init` |
| Binary | `Response`, `Responded Existence`, `Alternate Response`, `Chain Response`, `Not Response`, `Not Responded Existence`, `Not Chain Response`, `Precedence` ↩, `Alternate Precedence` ↩, `Chain Precedence` ↩, `Not Precedence` ↩, `Not Chain Precedence` ↩, `Choice`, `Exclusive Choice`, `Succession`, `Alternate Succession`, `Chain Succession`, `Not Succession`, `Not Chain Succession`, `Co-Existence`, `Not Co-Existence` |

Only these templates are translated into automata: `Absence`, `Existence`, `Exactly1`, `Responded Existence`, `Response`, `Not Response`, `Chain Response`, `Exclusive Choice`, `Precedence` and `Not Precedence`. The others are parsed but get an automaton with no states. In DECLARE-only mode this writes an empty `(or)` into the goal, which no plan can satisfy, so do not use them.

## 2. Data conditions

### 2.1 Syntax

```
<prefix>.<attribute> <operator> <value>
```

- **Prefix:** `A.` in the activation field and `T.` in the target field, in uppercase. Unary lines accept only `A.`. The prefix is cosmetic: a condition always applies to the activity of the field it is written in.
- **Spacing:** at least one space on each side of the operator. `A.x>10` is rejected.
- **Several conditions:** join them with ` and ` (or ` AND `). All parts must hold. `or` and parentheses are not supported.
- **No condition:** leave the field empty (`| |`) or leave it out (see [1.4](#14-constraint-lines)).

### 2.2 Operators

| Operator | Attribute types | Example |
|---|---|---|
| `>` | integer, float | `A.amount > 10` |
| `>=` | integer, float | `A.amount >= 10` |
| `<` | integer, float | `T.amount < 10` |
| `<=` | integer, float | `T.amount <= 10` |
| `=` | integer, float | `A.amount = 10` |
| `is` | categorical | `A.risk is very high` |

No other operator works. `!=`, `<>`, `is not`, `in` and `not in` are covered in [section 5](#5-known-limitations).

### 2.3 How a condition appears in the PDDL

Each condition is attached to an automaton transition as a predicate and a numeric function. Every condition also gets a `has_constraint` predicate.

| Condition | PDDL |
|---|---|
| `>= n` | `has_maj_c`, `(= (majority_constraint …) n)` |
| `<= n` | `has_min_c`, `(= (minority_constraint …) n)` |
| `= n` | `has_eq_c`, `(= (equality_constraint …) n)` |
| `is <value>` | `has_eq_c`, `(= (equality_constraint …) <code of value>)` |
| `> n` | split into `>= n` and `!= n`: `majority_constraint` and `inequality_constraint` |
| `< n` | split into `<= n` and `!= n`: `minority_constraint` and `inequality_constraint` |

## 3. Variable types

### 3.1 Numeric variables (integer and float)

- Declare them with `integer between` or `float between`.
- The value in a condition must be an integer, and may be negative. A decimal value such as `A.price > 2.5` crashes, even for a float attribute.
- The declared bounds are not used. Condition values and log values are not checked against them, and they do not appear in the PDDL.
- Use only `>`, `>=`, `<`, `<=` and `=`. A numeric attribute used with `is` is dropped without a message.
- Values in the log may be decimals (see [4.1](#41-event-log-xes)).

### 3.2 Categorical variables

- Declare them as a value list: `risk: c1, c2, c3, high, low, very high`.
- **A value can be any text** except that it cannot contain `,` or `|`, and cannot contain the words ` and ` or ` or ` (these separate conditions). Spaces inside a value are kept; spaces around it are removed. Spaces after the commas are optional.
- **Values are case-sensitive:** `High` and `high` are different values.
- **Each value gets a code: its position in the list, starting at 0.** The declaration above becomes:

  | Code | 0 | 1 | 2 | 3 | 4 | 5 |
  |---|---|---|---|---|---|---|
  | Value | `c1` | `c2` | `c3` | `high` | `low` | `very high` |

  The codes depend only on the order of the declaration, so reordering the list changes them. A value listed twice keeps its first position, with a warning.
- Only `is` works: `A.risk is very high`. The value is everything after `is`.
- The value in a condition must be declared. Otherwise the constraint is skipped with a message that lists the declared values.
- `=` on a categorical attribute is dropped without a message. `is not`, `in` and `not in` are not supported yet: the constraint is skipped with a message.
- The log and the substitutions file use the values themselves, not codes ([section 4](#4-related-input-files)).

### 3.3 String variables

There is no separate string type: declare string data as a categorical attribute that lists its values, for example `resource: Alice, Bob, Carol`.

- Values found in the log that are not declared are still accepted ([4.1](#41-event-log-xes)), but they cannot be used in conditions or chosen by the planner.
- A line like `name: string` declares a categorical attribute whose only value is `string`.
- DECLARE-only mode (no Petri net) writes every event attribute in the log into the problem, except `concept:name`, `lifecycle:transition` and `time:timestamp`, whether the model uses it or not. Attributes that are not declared in the model are written as numbers, so a string attribute such as `org:resource = "Alice"` produces an empty value and an invalid name, and the PDDL is invalid. Declare the attribute in the model, remove it from the log, or use the mixed mode (DECLARE and Petri net), which only writes attributes that appear in `bind` lines.

## 4. Related input files

### 4.1 Event log (.xes)

- The attribute key must equal the attribute name in the model, including case.
- **Numeric values:** use `int` or `float` attributes, for example `<float key="amount" value="20"/>`. Float values are written as Java prints them (`20` becomes `20.0`). Values of 10⁷ or more, and non-zero values below 10⁻³ (in absolute terms), are printed in scientific notation, such as `1.2345678E7`, and become wrong numbers once the letters are removed (`1.23456787`). Keep float values within that range.
- **Categorical values:** use a `string` attribute with the value itself, for example `<string key="risk" value="very high"/>`. It is replaced by its code.
  - A value that is not declared in the model gets the next free code after the declared ones (7, 8, … in the example above), and a warning is printed once per value. It never equals a declared value, so it never satisfies an `is` condition, but it can still be decoded ([4.4](#44-categorical-mapping-file-categorical_mappingtsv)).
  - A non-string XES attribute is used as Java prints it: `<float key="risk" value="0"/>` is the value `0.0`.

### 4.2 Variable values file

Example: `pddl_gen/src/main/resources/input/variable_values.txt`. Each line is `<value_name> <integer>`, separated by a single space:

```
v0 0
v15 15
```

- This file is only for **numeric** values. Blank lines are skipped. Any other line shape stops the run with `Parsing error!`.
- The value must be an integer.
- Each `value_name` becomes a PDDL object, so use letters and digits only.
- Categorical values do not belong here: their numbers come from the model ([3.2](#32-categorical-variables)). Entries named after a declared categorical value (such as the old `c1 1`) are ignored, with a message, unless a numeric substitution uses them.
- Names of the form `cv_<attribute>_<code>` are reserved for categorical values ([4.3](#43-variable-substitutions-file)). Defining one here stops the run.

### 4.3 Variable substitutions file

Example: `pddl_gen/src/main/resources/input/variable_subs/`. Each line is `<value> <activity> <attribute>`:

```
v15 ActivityG amount
high ActivityF risk
very high ActivityF risk
```

- **For a numeric attribute**, `<value>` is a name from the variable values file. This is not checked; a missing name produces PDDL that refers to an undeclared object.
- **For a categorical attribute**, `<value>` is one of the attribute's declared values, written as in the declaration. It may contain spaces: the last two words are always the activity and the attribute. The generator turns it into the PDDL object `cv_<attribute>_<code>` with `variable_value` equal to the code (`very high` above becomes `cv_risk_5` with value 5). A value that is not declared is skipped, with a warning.
- The planner can only set an attribute to the values listed for that activity and attribute. If no listed value satisfies a condition, the planner cannot fix a violation by changing that attribute.
- In mixed mode, activity names are translated to internal IDs, and lines with unknown activities are skipped. In DECLARE-only mode, lines are written as they are.

### 4.4 Categorical mapping file (`categorical_mapping.tsv`)

Every run writes `categorical_mapping.tsv` next to the problem files (`output/pddl/`). `create_pddl_files.py` moves it into each run folder together with the problems. Use it to translate codes back into values, for example when writing an aligned XES log from a plan.

The file is tab-separated and UTF-8 encoded, with one row per code:

```
attribute	code	label	value_name	declared
risk	0	c1	cv_risk_0	true
risk	5	very high	cv_risk_5	true
risk	6	medium		false
```

| Column | Meaning |
|---|---|
| `attribute` | Attribute name, as in the model and the log. |
| `code` | The number used in the PDDL (`trace_parameter`, `variable_value`, `equality_constraint`). |
| `label` | The value to write back. Tabs, line breaks and backslashes in values are escaped as `\t`, `\n`, `\r` and `\\`. |
| `value_name` | The PDDL object for this value, as it appears in plan actions. Empty for values that were not declared. |
| `declared` | `true` for values from the model; `false` for values that only occurred in the log. |

To decode a value, look up the row with the attribute and the code. A plan action names a `value_name`, and a final `trace_parameter` holds a code; both lead to one row. The planner only ever assigns declared values, so undeclared codes only appear on attributes that the plan left unchanged.

## 5. Known limitations

In the table below:
- **Rejected**: the line is skipped and an error message is printed.
- **Crash**: an exception is thrown while the model is loaded, and no PDDL is produced.
- **Silent**: there is no message, but the output does not match the input.

| Input | Result |
|---|---|
| `A.x != 10` | **Silent**: accepted, but the condition is left out of the PDDL. |
| `A.x <> 10` | Rejected. |
| `A.x > 2.5` (decimal value) | Crash. |
| `A.c is not v`, `A.c in v1, v2`, `A.c not in v1` | The constraint is skipped with a message (not supported yet). |
| `A.c is v` where `v` is not declared for `c` | The constraint is skipped with a message. |
| `… or …` / `… OR …` | Crash: `Conditions with OR currently unsupported!` |
| A categorical value containing the word ` and ` or ` or `, such as `Research and Development` | Rejected. |
| `(A.x > 10)` | Crash. |
| `A.x>10` (no spaces) | Rejected. |
| `a.x > 10` (lowercase prefix) | **Silent**: accepted, but the PDDL refers to a parameter `a.x` that does not exist. |
| An attribute name with `_`, `-` or `:` | Rejected. |
| An attribute that is not bound to the activity, or has no type | **Silent**: the constraint is dropped. |
| A type and operator that don't match, such as `A.risk = 2` or `A.amount is high` | **Silent**: the constraint is dropped. |
| `Chain Response` with more than one target condition | **Silent**: the negated target is built condition by condition (¬a ∧ ¬b instead of ¬a ∨ ¬b), so the automaton is only correct with a single target condition. |
| Correlation conditions (`A.x = T.x`), or a non-empty time condition field | Rejected. |
| A template without an automaton ([1.4](#14-constraint-lines)) | DECLARE-only mode: an empty `(or)` in the goal, so the problem is unsolvable. |

## 6. Where this is implemented

| Concern | Code |
|---|---|
| Line patterns | [IOManager.java](pddl_gen/src/main/java/translations/IOManager.java) (`getCompiledPatterns`, `addToMap`) |
| Splitting condition fields (optional and empty fields) | [IOManager.java](pddl_gen/src/main/java/translations/IOManager.java) (`splitConditionFields`) |
| Condition syntax check | [IOManager.java](pddl_gen/src/main/java/translations/IOManager.java) (`isConditionValid`, `isSubConditionValid`) |
| Condition parsing | [DeclareConstraint.java](pddl_gen/src/main/java/model/DeclareConstraint.java) (`parseConditionList`, `parseCategoricalCondition`) |
| Type check (constraint dropped on failure) | [DeclareConstraint.java](pddl_gen/src/main/java/model/DeclareConstraint.java) (`assignConditionsToAttributes`, `conditionMatchesType`) |
| Categorical lookup table | [Attribute.java](pddl_gen/src/main/java/model/Attribute.java) (`getDeclaredCode`, `encodeObserved`, `decode`) |
| Building constraints from lines | [DeclareModel.java](pddl_gen/src/main/java/model/DeclareModel.java) (`addIfValid`, `constructUnaryConstraint`, `constructBinaryConstraint`) |
| Encoding log values | [DeclareModel.java](pddl_gen/src/main/java/model/DeclareModel.java) (`toPddlValue`) |
| Categorical values in the variable files, mapping file | [CategoricalVariables.java](pddl_gen/src/main/java/translations/CategoricalVariables.java) (`resolve`, `mappingTable`) |
| Splitting `>` and `<` | [Transition.java](pddl_gen/src/main/java/Automaton/Transition.java) (`reformConditions`) |
| Negating conditions (Chain Response) | [Automaton.java](pddl_gen/src/main/java/Automaton/Automaton.java) (`getOppositeConditions`) |
| Conditions in the PDDL | [PDDLGenerator.java](pddl_gen/src/main/java/translations/PDDLGenerator.java), [MixedModel.java](pddl_gen/src/main/java/model/MixedModel.java) (`getConditionString`) |
| Log values in the PDDL | [PDDLGenerator.java](pddl_gen/src/main/java/translations/PDDLGenerator.java), [PDDLGeneratorMixedModel.java](pddl_gen/src/main/java/translations/PDDLGeneratorMixedModel.java) (`buildTraceDeclaration`) |
| Reading the variable files | [IOManager.java](pddl_gen/src/main/java/translations/IOManager.java) (`readVariableAssignments`, `readVariablesSubstitutions`) |
