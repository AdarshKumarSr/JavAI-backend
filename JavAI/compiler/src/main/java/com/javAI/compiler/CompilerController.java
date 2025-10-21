package com.javAI.compiler;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.io.*;
import java.util.concurrent.*;

@RestController
public class CompilerController {

    @PostMapping("/run")
    public ResponseEntity<String> runCode(@RequestBody CodeRequest codeRequest) {
        File sourceFile = new File("Main.java");
        File classFile = new File("Main.class");

        try {
            // 1️⃣ Write user's code to Main.java
            try (FileWriter writer = new FileWriter(sourceFile)) {
                writer.write(codeRequest.getCode());
            }

            // 2️⃣ Compile the Java code
            ProcessBuilder compileBuilder = new ProcessBuilder("javac", "Main.java");
            Process compileProcess = compileBuilder.start();
            compileProcess.waitFor();

            // If compilation failed
            if (compileProcess.exitValue() != 0) {
                String error = new String(compileProcess.getErrorStream().readAllBytes());
                return ResponseEntity.badRequest().body("Compilation Error:\n" + error);
            }

            // 3️⃣ Run the compiled program
            ProcessBuilder runBuilder = new ProcessBuilder("java", "Main");
            Process runProcess = runBuilder.start();

            // 4️⃣ Write input to the program (if provided)
            String input = codeRequest.getInput();
            if (input != null && !input.trim().isEmpty()) {
                try (BufferedWriter writer = new BufferedWriter(
                        new OutputStreamWriter(runProcess.getOutputStream()))) {
                    writer.write(input.trim());
                    writer.newLine(); // ensures Scanner reads last line
                    writer.flush();
                }
            } else {
                runProcess.getOutputStream().close();
            }

            // 5️⃣ Capture program output and errors (with timeout)
            ExecutorService executor = Executors.newSingleThreadExecutor();
            Future<String> future = executor.submit(() -> {
                String output = new String(runProcess.getInputStream().readAllBytes());
                String error = new String(runProcess.getErrorStream().readAllBytes());
                if (!error.isEmpty()) {
                    if (error.contains("NoSuchElementException")) {
                        error = "⚠️ Your program expected more input than provided!";
                    }
                    return "Runtime Error:\n" + error;
                }
                return output;
            });

            String result;
            try {
                // ⏳ 5 seconds timeout for infinite loops
                result = future.get(5, TimeUnit.SECONDS);
            } catch (TimeoutException e) {
                runProcess.destroyForcibly();
                result = "⏱️ Execution timed out! (possible infinite loop)";
            }

            executor.shutdownNow();
            return ResponseEntity.ok(result);

        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body("Server Error: " + e.getMessage());
        } finally {
            // 6️⃣ Clean up temp files
            if (sourceFile.exists()) sourceFile.delete();
            if (classFile.exists()) classFile.delete();
        }
    }
}
