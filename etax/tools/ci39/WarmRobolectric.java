import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import org.robolectric.internal.dependency.MavenDependencyResolver;
import org.robolectric.plugins.DefaultSdkProvider;

// Use exactly the resolver and SDK catalog from the project's verified
// Robolectric dependency; its Maven resolver checks downloaded hashes.
class WarmRobolectric {
    public static void main(String[] args) throws Exception {
        Path destination = Path.of(args[0]);
        Files.createDirectories(destination);
        var provider = new DefaultSdkProvider(new MavenDependencyResolver());
        int count = 0;
        for (var sdk : provider.getSdks()) {
            if (sdk.getApiLevel() != 30 && sdk.getApiLevel() < 33 || sdk.getApiLevel() > 37) continue;
            Path jar = sdk.getJarPath();
            if (sdk.getApiLevel() == 30) {
                var sha = java.security.MessageDigest.getInstance("SHA-256");
                try (var in = new java.security.DigestInputStream(Files.newInputStream(jar), sha)) {
                    in.transferTo(java.io.OutputStream.nullOutputStream());
                }
                if (!java.util.HexFormat.of().formatHex(sha.digest()).equals(
                    "7f4accae465a47e75e7591877b98e71fb982a908cffc4ba4b3ca0319cb6a0a10")) {
                    throw new SecurityException("API 30 SDK checksum mismatch");
                }
            }
            Files.copy(jar, destination.resolve(jar.getFileName()), StandardCopyOption.REPLACE_EXISTING);
            System.out.println("Prewarmed Robolectric API " + sdk.getApiLevel() + ": " + jar.getFileName());
            count++;
        }
        if (count != 6) throw new IllegalStateException("Expected six SDKs, got " + count);
        System.exit(0);
    }
}
