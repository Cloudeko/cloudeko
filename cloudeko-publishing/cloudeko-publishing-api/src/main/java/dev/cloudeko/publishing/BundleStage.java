package dev.cloudeko.publishing;

/**
 * The stages of the bundle pipeline, in the order they run.
 */
public enum BundleStage {
  /**
   * Adds the files that the bundle contains as they are.
   */
  RESOLVE,
  /**
   * Replaces entries with changed ones.
   */
  TRANSFORM,
  /**
   * Adds files made from the entries, such as the manifest.
   */
  GENERATE,
  /**
   * Writes the entries to the disk. Only this stage writes to the disk.
   */
  WRITE
}
