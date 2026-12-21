package br.discnet.discpad;

interface PadOutput extends AutoCloseable {
    void update(PadState state);
    void mouseMove(int x, int y);
    void mouseButtons(int buttons);
    void mouseTap(boolean right);
    void resetInputs();
    @Override void close();
}
