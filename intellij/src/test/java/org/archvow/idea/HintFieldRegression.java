package org.archvow.idea;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;

/** 1.6.6: an empty field shows its grey hint (IntelliJ ignores "JTextField.placeholderText"); a filled one does not. */
public final class HintFieldRegression {
    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ArchvowHintField field = new ArchvowHintField("", 20, "/path/to/templates/acme-pipeline");
            int empty = inked(field);
            field.setText("x");
            int filled = inked(field);
            if (empty <= filled + 20) throw new AssertionError("The hint is drawn while empty: " + empty + " vs " + filled);
            field.setText("");
            field.setHint("");
            if (inked(field) > filled + 20) throw new AssertionError("No hint, nothing drawn");
            System.out.println("HintFieldRegression OK");
        });
    }

    /** How many pixels differ from the field's background. */
    private static int inked(JTextField field) {
        field.setSize(300, 28);
        field.doLayout();
        BufferedImage image = new BufferedImage(300, 28, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        field.paint(g);
        g.dispose();
        int background = image.getRGB(150, 1);
        int count = 0;
        for (int x = 0; x < 300; x++) for (int y = 0; y < 28; y++) if (image.getRGB(x, y) != background) count++;
        return count;
    }
}
