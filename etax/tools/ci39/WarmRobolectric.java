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
            if (sdk.getApiLevel() < 33 || sdk.getApiLevel() > 37) continue;
            Path jar = sdk.getJarPath();
            Files.copy(jar, destination.resolve(jar.getFileName()), StandardCopyOption.REPLACE_EXISTING);
            System.out.println("Prewarmed Robolectric API " + sdk.getApiLevel() + ": " + jar.getFileName());
            count++;
        }
        if (count != 5) throw new IllegalStateException("Expected five SDKs, got " + count);
        System.exit(0);
    }
}
