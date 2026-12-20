;; Optimised version of domain_with_failureSmallCostDel.pddl (same problem files, same optimal costs).
;; Change log (see the accompanying review for the reasoning behind every item):
;;  [C1] Trace positions are action parameters, not quantified variables.
;;  [C2] Compact bookkeeping fluents: violated/2 instead of invalid/3, one global busy flag.
;;  [C3] Canonical states: trace payload never overwritten; changed/added values live in a
;;       pending store that is cleared as soon as the event/addition is processed.
;;  [C4] Failure states are never entered (blocked by precondition) -> no failure flag.
;;  [C5] One evaluation action (check_payload) and one move action (sync-actions) shared by
;;       the trace path and the addition path; validate-payload only loads the payload.
;;  [C6] Relevance checks of change_value / move_in_model_parameter are lifted over the
;;       witnessing automaton transition (?s1 ?s2) so ENHSP prunes them at grounding time.
;;  [C7] Additions without parameters take two steps (add_action_noparam -> sync-actions).
;;  [C8] No nested quantifiers: ENHSP re-runs its substitution machinery for every inner
;;       quantifier instance, so exists-inside-forall is replaced by flat foralls.
;;  [C9] FIX (inherited from the original domain): a parameter of an added activity may also be
;;       set for an arc between two goal states (e.g. sDEC4_1 -> sDEC4_2 in problem19). Only arcs
;;       that leave a goal state for a non-goal state are excluded, as in
;;       domain_with_failureSmallConstrainedChange.pddl. Touches add_action and move_in_model_parameter.
;;  [C10] FIX (inherited from the original domain): the relevance check of change_value demanded
;;       "satisfy" for arcs into a goal state and "violate" for arcs out of one, which is
;;       contradictory for goal -> goal arcs, so no change could ever be justified by such an arc.
;;       Both rules now only apply to arcs that cross the goal boundary; goal -> goal arcs accept
;;       any substitution value.
;; ENHSP pitfalls this file deliberately avoids:
;;  - negation over a comparison with an undefined fluent is FALSE (never write (not (< x undef)));
;;  - an unconditional forall containing a numeric assign is silently dropped (wrap it in when);
;;  - a when-condition made of a single static comparison is mis-handled.

(define (domain trace-alignment)

  (:requirements :strips :typing :equality :adl :fluents :action-costs)

  (:types activity automaton_state trace_state parameter_name value_name)

  (:predicates
    ;; ---- static: written by the generator ----
    (trace ?t1 - trace_state ?a - activity ?t2 - trace_state)
    (automaton ?s1 - automaton_state ?a - activity ?s2 - automaton_state)
    (goal_state ?s - automaton_state)
    (failure_state ?s - automaton_state)
    (has_parameter ?a - activity ?pn - parameter_name ?t1 - trace_state ?t2 - trace_state)
    (has_constraint ?a - activity ?pn - parameter_name ?s1 - automaton_state ?s2 - automaton_state)
    (has_substitution_value ?vn - value_name ?a - activity ?pn - parameter_name)
    ;; ---- dynamic ----
    (cur_t_state ?t - trace_state)
    (cur_s_state ?s - automaton_state)
    (busy)                          ; [C2] a sync or an addition is in progress
    (after_change)                  ; current event carries at least one changed value
    (adding ?a - activity)          ; ?a is being added, its parameters may be set
    (loaded ?a - activity)          ; payload of the consumed ?a-event is in the pending store
    (moving ?a - activity)          ; violated/2 is computed, automata must move on ?a
    (moving_added)                  ; the pending move comes from an addition
    (pending ?pn - parameter_name)  ; [C3] pending store: value of ?pn for the event being processed
    (violated ?s1 - automaton_state ?s2 - automaton_state)  ; [C2] transition of the current activity is blocked
  )

  (:functions
    (total_cost)
    ;; static: written by the generator
    (trace_parameter ?a - activity ?pn - parameter_name ?t1 - trace_state ?t2 - trace_state)
    (majority_constraint ?a - activity ?pn - parameter_name ?s1 - automaton_state ?s2 - automaton_state)
    (minority_constraint ?a - activity ?pn - parameter_name ?s1 - automaton_state ?s2 - automaton_state)
    (interval_constraint_lower ?a - activity ?pn - parameter_name ?s1 - automaton_state ?s2 - automaton_state)
    (interval_constraint_higher ?a - activity ?pn - parameter_name ?s1 - automaton_state ?s2 - automaton_state)
    (equality_constraint ?a - activity ?pn - parameter_name ?s1 - automaton_state ?s2 - automaton_state)
    (inequality_constraint ?a - activity ?pn - parameter_name ?s1 - automaton_state ?s2 - automaton_state)
    (variable_value ?var - value_name)
    (change_cost ?a - activity)
    (delete_cost ?a - activity)
    (set_cost ?a - activity)
    (add_cost ?a - activity)
    ;; dynamic
    (pending_value ?pn - parameter_name)  ; [C3]
  )

  ;; ===================================================================================
  ;; SUBSTITUTION: change parameter ?pn of the current trace event to ?vn.
  ;; [C6] ?s1 ?s2 is the automaton transition that justifies the change; every static
  ;; condition (including all numeric comparisons) is evaluated once at grounding time.
  ;; [C3] the new value goes to the pending store, trace_parameter stays untouched.
  ;; [C10] non-goal -> goal arc: the value must satisfy the constraint (enter the goal);
  ;;       goal -> non-goal arc: it must violate it (stay in the goal); other arcs: any value.
  ;; ===================================================================================
  (:action change_value
    :parameters (?a - activity ?pn - parameter_name ?vn - value_name ?s1 ?s2 - automaton_state)
    :precondition (and
      (has_substitution_value ?vn ?a ?pn)
      (automaton ?s1 ?a ?s2)
      (has_constraint ?a ?pn ?s1 ?s2)
      (imply (and (goal_state ?s2) (not (goal_state ?s1)))
        (or (> (variable_value ?vn) (majority_constraint ?a ?pn ?s1 ?s2))
            (< (variable_value ?vn) (minority_constraint ?a ?pn ?s1 ?s2))
            (= (variable_value ?vn) (equality_constraint ?a ?pn ?s1 ?s2))
            (> (variable_value ?vn) (inequality_constraint ?a ?pn ?s1 ?s2))
            (< (variable_value ?vn) (inequality_constraint ?a ?pn ?s1 ?s2))))
      (imply (and (goal_state ?s1) (not (goal_state ?s2)))
        (or (< (variable_value ?vn) (majority_constraint ?a ?pn ?s1 ?s2))
            (> (variable_value ?vn) (minority_constraint ?a ?pn ?s1 ?s2))
            (= (variable_value ?vn) (inequality_constraint ?a ?pn ?s1 ?s2))
            (> (variable_value ?vn) (equality_constraint ?a ?pn ?s1 ?s2))
            (< (variable_value ?vn) (equality_constraint ?a ?pn ?s1 ?s2))))
      (cur_s_state ?s1)
      (not (busy))
      (not (pending ?pn))
      (exists (?t1 ?t2 - trace_state)
        (and (cur_t_state ?t1) (trace ?t1 ?a ?t2) (has_parameter ?a ?pn ?t1 ?t2)
             (or (< (trace_parameter ?a ?pn ?t1 ?t2) (variable_value ?vn))
                 (> (trace_parameter ?a ?pn ?t1 ?t2) (variable_value ?vn))))))
    :effect (and
      (increase (total_cost) (change_cost ?a))
      (after_change)
      (pending ?pn)
      (assign (pending_value ?pn) (variable_value ?vn))))

  ;; ===================================================================================
  ;; DELETION of the current trace event. [C1] trace positions are parameters.
  ;; ===================================================================================
  (:action del
    :parameters (?a - activity ?t1 - trace_state ?t2 - trace_state)
    :precondition (and
      (trace ?t1 ?a ?t2)
      (cur_t_state ?t1)
      (not (busy))
      (not (after_change))
      ;(exists (?s1 ?s2 - automaton_state)
      ;  (and (cur_s_state ?s1) (automaton ?s1 ?a ?s2)))
        )
    :effect (and
      (not (cur_t_state ?t1))
      (cur_t_state ?t2)
      (increase (total_cost) (delete_cost ?a))))

  ;; ===================================================================================
  ;; ADDITION with parameters: add_action -> move_in_model_parameter+ -> check_payload
  ;; -> sync-actions.  Requires (1) a useful transition from a non-goal state, as the original
  ;; add_action, and (2) [C9] a constrained transition a parameter can serve: one that does not
  ;; leave a goal state for a non-goal state. Without (2) add_action_noparam covers the case.
  ;; ===================================================================================
  (:action add_action
    :parameters (?a - activity)
    :precondition (and
      (not (busy))
      (not (after_change))
      (exists (?s1 ?s2 - automaton_state)
        (and (cur_s_state ?s1) (not (goal_state ?s1)) (automaton ?s1 ?a ?s2) (not (failure_state ?s2))))
      (exists (?s1 ?s2 - automaton_state ?pn - parameter_name)
        (and (cur_s_state ?s1) (or (goal_state ?s2) (not (goal_state ?s1))) (automaton ?s1 ?a ?s2)
             (has_constraint ?a ?pn ?s1 ?s2) (not (failure_state ?s2))))
      (not (exists (?t1 ?t2 - trace_state ?pn - parameter_name)
        (and (cur_t_state ?t1) (trace ?t1 ?a ?t2) (has_parameter ?a ?pn ?t1 ?t2)))))
    :effect (and
      (increase (total_cost) (add_cost ?a))
      (busy)
      (adding ?a)))

  ;; [C6] lifted over the witnessing transition, like change_value.
  ;; [C9] the witnessing arc may start in a goal state if it also ends in one.
  (:action move_in_model_parameter
    :parameters (?a - activity ?pn - parameter_name ?vn - value_name ?s1 ?s2 - automaton_state)
    :precondition (and
      (has_substitution_value ?vn ?a ?pn)
      (automaton ?s1 ?a ?s2)
      (has_constraint ?a ?pn ?s1 ?s2)
      (or (goal_state ?s2) (not (goal_state ?s1)))
      (not (failure_state ?s2))
      (or (> (variable_value ?vn) (majority_constraint ?a ?pn ?s1 ?s2))
          (< (variable_value ?vn) (minority_constraint ?a ?pn ?s1 ?s2))
          (= (variable_value ?vn) (equality_constraint ?a ?pn ?s1 ?s2))
          (> (variable_value ?vn) (inequality_constraint ?a ?pn ?s1 ?s2))
          (< (variable_value ?vn) (inequality_constraint ?a ?pn ?s1 ?s2)))
      (adding ?a)
      (cur_s_state ?s1)
      (not (pending ?pn)))
    :effect (and
      (increase (total_cost) (set_cost ?a))
      (pending ?pn)
      (assign (pending_value ?pn) (variable_value ?vn))))

  ;; [C7] ADDITION without parameters: every constrained transition is violated (no value
  ;; is set), sync-actions then checks progress and failure exactly as for other additions.
  (:action add_action_noparam
    :parameters (?a - activity)
    :precondition (and
      (not (busy))
      (not (after_change))
      (exists (?s1 ?s2 - automaton_state)
        (and (cur_s_state ?s1) (not (goal_state ?s1)) (automaton ?s1 ?a ?s2) (not (failure_state ?s2))))
      (not (exists (?t1 ?t2 - trace_state ?pn - parameter_name)
        (and (cur_t_state ?t1) (trace ?t1 ?a ?t2) (has_parameter ?a ?pn ?t1 ?t2)))))
    :effect (and
      (increase (total_cost) (add_cost ?a))
      (busy)
      (moving ?a)
      (moving_added)
      (forall (?pn - parameter_name ?s1 ?s2 - automaton_state)
        (when (and (cur_s_state ?s1) (automaton ?s1 ?a ?s2) (has_constraint ?a ?pn ?s1 ?s2))
          (violated ?s1 ?s2)))))

  ;; ===================================================================================
  ;; SYNC step 1: consume the current trace event and load its (unchanged) payload into
  ;; the pending store. [C5] no constraint evaluation here any more.
  ;; ===================================================================================
  (:action validate-payload
    :parameters (?t1 - trace_state ?a - activity ?t2 - trace_state)
    :precondition (and
      (trace ?t1 ?a ?t2)
      (cur_t_state ?t1)
      (not (busy))
      (exists (?s1 ?s2 - automaton_state)
        (and (cur_s_state ?s1) (not (failure_state ?s1)) (not (goal_state ?s1))
             (automaton ?s1 ?a ?s2) (not (failure_state ?s2)))))
    :effect (and
      (busy)
      (loaded ?a)
      (not (after_change))
      (not (cur_t_state ?t1))
      (cur_t_state ?t2)
      (forall (?pn - parameter_name)
        (when (and (cur_t_state ?t1) (has_parameter ?a ?pn ?t1 ?t2) (not (pending ?pn)))
          (and (pending ?pn) (assign (pending_value ?pn) (trace_parameter ?a ?pn ?t1 ?t2)))))))

  ;; ===================================================================================
  ;; [C5] Shared evaluation (sync step 2 / addition step 3): a transition of ?a is violated
  ;; if some constrained parameter is missing or its pending value breaks the constraint.
  ;; Only positive comparisons are used (undefined constraint functions evaluate to false).
  ;; The pending store is cleared here; conditions read the pre-state, so this is safe.
  ;; ===================================================================================
  (:action check_payload
    :parameters (?a - activity)
    :precondition (or (loaded ?a)
                      (and (adding ?a) (exists (?pn - parameter_name) (pending ?pn))))
    :effect (and
      (not (adding ?a))
      (not (loaded ?a))
      (moving ?a)
      (when (adding ?a) (moving_added))
      (forall (?pn - parameter_name)
        (when (pending ?pn) (and (not (pending ?pn)) (assign (pending_value ?pn) 0))))
      (forall (?pn - parameter_name ?s1 ?s2 - automaton_state)
        (when (and (cur_s_state ?s1) (automaton ?s1 ?a ?s2) (has_constraint ?a ?pn ?s1 ?s2)
                   (or (not (pending ?pn))
                       (< (pending_value ?pn) (majority_constraint ?a ?pn ?s1 ?s2))
                       (> (pending_value ?pn) (minority_constraint ?a ?pn ?s1 ?s2))
                       (< (pending_value ?pn) (interval_constraint_lower ?a ?pn ?s1 ?s2))
                       (> (pending_value ?pn) (interval_constraint_higher ?a ?pn ?s1 ?s2))
                       (< (pending_value ?pn) (equality_constraint ?a ?pn ?s1 ?s2))
                       (> (pending_value ?pn) (equality_constraint ?a ?pn ?s1 ?s2))
                       (= (pending_value ?pn) (inequality_constraint ?a ?pn ?s1 ?s2))))
          (violated ?s1 ?s2)))))

  ;; ===================================================================================
  ;; [C5] Shared move (sync step 3 / addition step 4).
  ;; [C4] Not applicable if a non-violated transition would enter a failure state.
  ;; For additions the original also demanded real progress (a useful transition fires).
  ;; ===================================================================================
  (:action sync-actions
    :parameters (?a - activity)
    :precondition (and
      (moving ?a)
      (not (exists (?s1 ?s2 - automaton_state)
        (and (cur_s_state ?s1) (automaton ?s1 ?a ?s2) (failure_state ?s2) (not (violated ?s1 ?s2)))))
      (or (not (moving_added))
          (exists (?s1 ?s2 - automaton_state)
            (and (cur_s_state ?s1) (not (goal_state ?s1)) (automaton ?s1 ?a ?s2)
                 (not (failure_state ?s2)) (not (violated ?s1 ?s2))))))
    :effect (and
      (not (busy))
      (not (moving ?a))
      (not (moving_added))
      (forall (?s1 ?s2 - automaton_state)
        (when (and (cur_s_state ?s1) (automaton ?s1 ?a ?s2) (not (violated ?s1 ?s2)))
          (and (not (cur_s_state ?s1)) (cur_s_state ?s2))))
      (forall (?s1 ?s2 - automaton_state)
        (when (violated ?s1 ?s2) (not (violated ?s1 ?s2))))))
)
