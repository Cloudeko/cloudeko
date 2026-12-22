package dev.cloudeko.orchestrator.evaluation;

sealed interface Evaluation {

  record Known(Object value, Object shown, boolean isSensitive) implements Evaluation {
  }

  record Unknown() implements Evaluation {
  }
}
