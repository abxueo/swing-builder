import javax.swing.*;
import java.awt.*;
import java.awt.Insets;

public class Meas extends JFrame {

    // ==== Swing Builder: BEGIN (auto-generated, do not edit) ====
    // ---- 控件字段 ----
    private JPanel mainPanel;
    private JButton w0;
    private JRadioButton w1;
    private JRadioButton w2;
    private JCheckBox w3;
    private JCheckBox w4;
    private JLabel w5;

    // ---- 访问器 ----
    public JPanel getMainPanel() {
        return mainPanel;
    }
    public JButton getW0() {
        return w0;
    }
    public JRadioButton getW1() {
        return w1;
    }
    public JRadioButton getW2() {
        return w2;
    }
    public JCheckBox getW3() {
        return w3;
    }
    public JCheckBox getW4() {
        return w4;
    }
    public JLabel getW5() {
        return w5;
    }

    private void initComponents() {
        mainPanel = new JPanel();
        mainPanel.setLayout(null);
        w0 = new JButton();
        w0.setText("切换");
        w0.setBounds(350, 35, 100, 30);
        w1 = new JRadioButton();
        w1.setText("单选框");
        w1.setBounds(75, 70, 100, 24);
        w2 = new JRadioButton();
        w2.setText("单选框");
        w2.setBounds(75, 110, 100, 24);
        w3 = new JCheckBox();
        w3.setText("复选框");
        w3.setBounds(60, 200, 100, 24);
        w4 = new JCheckBox();
        w4.setText("复选框");
        w4.setBounds(220, 200, 100, 24);
        w5 = new JLabel();
        w5.setText("标签");
        w5.setBounds(50, 325, 640, 33);
        mainPanel.add(w0);
        mainPanel.add(w1);
        mainPanel.add(w2);
        mainPanel.add(w3);
        mainPanel.add(w4);
        mainPanel.add(w5);
    }

    public Meas() {
        initComponents();
        setTitle("My Form");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setContentPane(mainPanel);
        setSize(750, 550);
        setLocationRelativeTo(null);
    }

    // ==== Swing Builder: END ====

    // ==== Swing Builder: EVENTS BEGIN (yours, safe from regeneration) ====
    // ==== Swing Builder: EVENTS END ====

    // ==== Swing Builder: MODEL BEGIN ====
    // SB1|JFrame|Meas||750|550|TXkgRm9ybQ|c3lzdGVt
    // N|0|JPanel|mainPanel||0|0|730|490|null||2|2|Y|center|0|0|1|1||||0|0|0|-1||||
    // N|1|JButton|w0|5YiH5o2i|350|35|100|30|null||2|2|Y|center|0|0|1|1||||0|0|0|-1||||
    // N|1|JRadioButton|w1|5Y2V6YCJ5qGG|75|70|100|24|null||2|2|Y|center|0|0|1|1||||0|0|0|-1||||
    // N|1|JRadioButton|w2|5Y2V6YCJ5qGG|75|110|100|24|null||2|2|Y|center|0|0|1|1||||0|0|0|-1||||
    // N|1|JCheckBox|w3|5aSN6YCJ5qGG|60|200|100|24|null||2|2|Y|center|0|0|1|1||||0|0|0|-1||||
    // N|1|JCheckBox|w4|5aSN6YCJ5qGG|220|200|100|24|null||2|2|Y|center|0|0|1|1||||0|0|0|-1||||
    // N|1|JLabel|w5|5qCH562-|50|325|640|33|null||2|2|Y|center|0|0|1|1||||0|0|0|-1||||
    // ==== Swing Builder: MODEL END ====

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
            }
            new Meas().setVisible(true);
        });
    }

}
