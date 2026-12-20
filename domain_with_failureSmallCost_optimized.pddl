;; Optimised version of domain_with_failureSmallCost.pddl (same problem files, same optimal costs).
;; Same change set as domain_with_failureSmallCostDel_optimized.pddl, adapted to this domain:
;;  [C1] trace positions are action parameters       [C2] violated/2 + one busy flag
;;  [C3] canonical states via a pending store         [C4] failure states blocked by precondition
;;  [C5] shared check_payload / sync-actions          [C6] move_in_model_parameter lifted over ?s2
;;  [C7] addition without parameters in two steps (add_action_noparam -> sync-actions)
;;  [C8] no nested quantifiers: ENHSP re-runs its substitution machinery for every inner
;;       quantifier instance, so exists-inside-forall is replaced by flat foralls
;;  [S1] skip-unused only between pipelines; del of an unused event (dominated by the free skip) pruned
;;  [S2] change_value to the value already in the trace (a dominated no-op) pruned
;;  [S3] BUG FIX w.r.t. the original: a parameter set by move_in_model_parameter is ONE value of
;;       the added event and applies to every automaton arc (original: one value and one set_cost
;;       per automaton, so two constraints on the same activity/attribute could get different values).
;; Semantics kept from the original SmallCost domain: unrestricted deletion and the structural
;; relevance check for changes.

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
    (busy)
    (after_change)
    (adding ?a - activity)
    (loaded ?a - activity)
    (moving ?a - activity)
    (moving_added)
    (pending ?pn - parameter_name)   ; [S3] value of ?pn for the event being processed (all automata)
    (violated ?s1 - automaton_state ?s2 - automaton_state)
  )

  (:functions
    (total_cost)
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
    (pending_value ?pn - parameter_name)
  )

  ;; SUBSTITUTION ------------------------------------------------------------------------
  (:action change_value
    :parameters (?t1 - trace_state ?a - activity ?t2 - trace_state ?pn - parameter_name ?vn - value_name)
    :precondition (and
      (trace ?t1 ?a ?t2)
      (has_parameter ?a ?pn ?t1 ?t2)
      (has_substitution_value ?vn ?a ?pn)
      (or (< (trace_parameter ?a ?pn ?t1 ?t2) (variable_value ?vn))          ; [S2]
          (> (trace_parameter ?a ?pn ?t1 ?t2) (variable_value ?vn)))
      (cur_t_state ?t1)
      (not (busy))
      (not (pending ?pn))
      (exists (?s1 ?s2 - automaton_state)
        (and (cur_s_state ?s1) (automaton ?s1 ?a ?s2) (has_constraint ?a ?pn ?s1 ?s2))))
    :effect (and
      (increase (total_cost) (change_cost ?a))
      (after_change)
      (pending ?pn)
      (assign (pending_value ?pn) (variable_value ?vn))))

  ;; DELETION ----------------------------------------------------------------------------
  (:action del
    :parameters (?a - activity ?t1 - trace_state ?t2 - trace_state)
    :precondition (and
      (trace ?t1 ?a ?t2)
      (exists (?s1 ?s2 - automaton_state)                                    ; [S1]
        (and (automaton ?s1 ?a ?s2) (not (failure_state ?s2))))
      (cur_t_state ?t1)
      (not (busy))
      (not (after_change)))
    :effect (and
      (not (cur_t_state ?t1))
      (cur_t_state ?t2)
      (increase (total_cost) (delete_cost ?a))))

  ;; SKIP an event whose activity no automaton cares about ------------------------------
  (:action skip-unused
    :parameters (?t1 - trace_state ?a - activity ?t2 - trace_state)
    :precondition (and
      (trace ?t1 ?a ?t2)
      (not (exists (?s1 ?s2 - automaton_state)
        (and (automaton ?s1 ?a ?s2) (not (failure_state ?s2)))))
      (cur_t_state ?t1)
      (not (busy)))                                                          ; [S1]
    :effect (and
      (not (cur_t_state ?t1))
      (cur_t_state ?t2)))

  ;; ADDITION with parameters ------------------------------------------------------------
  (:action add_action
    :parameters (?a - activity)
    :precondition (and
      (not (busy))
      (not (after_change))
      (exists (?s1 ?s2 - automaton_state ?pn - parameter_name)
        (and (cur_s_state ?s1) (not (goal_state ?s1)) (not (failure_state ?s1))
             (automaton ?s1 ?a ?s2) (has_constraint ?a ?pn ?s1 ?s2) (not (failure_state ?s2)))))
    :effect (and
      (increase (total_cost) (add_cost ?a))
      (busy)
      (adding ?a)))

  ;; [C6] the original already had ?s1 as a parameter; ?s2 (the witness) is lifted too.
  ;; [S3] the value is stored once and check_payload applies it to every automaton arc.
  (:action move_in_model_parameter
    :parameters (?a - activity ?s1 - automaton_state ?pn - parameter_name ?vn - value_name ?s2 - automaton_state)
    :precondition (and
      (has_substitution_value ?vn ?a ?pn)
      (automaton ?s1 ?a ?s2)
      (has_constraint ?a ?pn ?s1 ?s2)
      (not (goal_state ?s1))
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
        (and (cur_s_state ?s1) (not (goal_state ?s1)) (not (failure_state ?s1))
             (automaton ?s1 ?a ?s2) (not (failure_state ?s2)))))
    :effect (and
      (increase (total_cost) (add_cost ?a))
      (busy)
      (moving ?a)
      (moving_added)
      (forall (?pn - parameter_name ?s1 ?s2 - automaton_state)
        (when (and (cur_s_state ?s1) (automaton ?s1 ?a ?s2) (has_constraint ?a ?pn ?s1 ?s2))
          (violated ?s1 ?s2)))))

  ;; SYNC step 1: consume the event, load its payload into the pending store ------------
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

  ;; [C5] shared evaluation ----------------------------------------------------------------
  (:action check_payload
    :parameters (?a - activity)
    :precondition (or (loaded ?a)
                      (and (adding ?a)
                           (exists (?pn - parameter_name) (pending ?pn))))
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

  ;; [C5][C4] shared move ------------------------------------------------------------------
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
