package android.os;
/** So para compilar: a classe de verdade e do proprio Android. */
public class UpdateEngine {
    public boolean bind(UpdateEngineCallback c) { return false; }
    public void applyPayload(String url, long offset, long size, String[] headers) { }
    public void cancel() { } public void suspend() { } public void resume() { }
    public int cleanupAppliedPayload() { return 0; }
}
