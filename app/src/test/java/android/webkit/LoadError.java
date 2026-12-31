package android.webkit;

/** The constructor of WebResourceError is only visible in its own package. */
public class LoadError extends WebResourceError {
    private final String text;

    public LoadError(String text) {
        this.text = text;
    }

    @Override
    public int getErrorCode() {
        return -2;
    }

    @Override
    public CharSequence getDescription() {
        return text;
    }
}
