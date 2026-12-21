package dev.asf.quality.scanner;

/** A tool that could not run or whose output cannot be read. Its message holds nothing of the files that it read. */
class ToolFailure extends RuntimeException {

    ToolFailure(String message) {
        super(message);
    }
}
