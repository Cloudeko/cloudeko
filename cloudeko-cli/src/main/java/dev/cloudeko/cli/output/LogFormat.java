package dev.cloudeko.cli.output;

import dev.cloudeko.runtime.workload.LogLine;
import dev.cloudeko.runtime.workload.LogStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class LogFormat {

  private static final List<Color> PALETTE = List.of(Color.CYAN, Color.MAGENTA, Color.YELLOW, Color.GREEN,
      Color.BLUE, Color.BRIGHT_MAGENTA);

  private final TextStyle style;
  private final Map<String, Color> colorsByWorkload = new LinkedHashMap<>();
  private int width;

  public LogFormat(TextStyle style) {
    this.style = style;
  }

  public synchronized void add(List<String> workloads) {
    for (String workload : workloads) {
      colorsByWorkload.computeIfAbsent(workload, _ -> PALETTE.get(colorsByWorkload.size() % PALETTE.size()));
      width = Math.max(width, workload.length());
    }
  }

  public synchronized String format(LogLine line) {
    add(List.of(line.getWorkload()));
    String separator = line.getStream() == LogStream.STDERR ? style.paint(Color.RED, "|") : "|";
    return style.paint(colorsByWorkload.get(line.getWorkload()), line.getWorkload() + " ".repeat(width - line
        .getWorkload().length())) + " " + separator + " " + line.getText();
  }
}
