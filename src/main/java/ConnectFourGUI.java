import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javafx.application.Application;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.RowConstraints;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.ArcType;
import javafx.stage.Stage;
import javafx.stage.Screen;

/**
 * Displays a Connect Four board and forwards player clicks to GameEngine.
 * The engine owns the tokens and turns; this class draws that state and handles
 * window controls.
 */
public class ConnectFourGUI extends Application {
    //private final GameEngine engine = new GameEngine();
    private GameEngine engine;
    private Circle[][] cells;
    private final Map<Integer, String> tokenColors = new HashMap<>();
    // Keep references to the shapes so moves can update the existing
    // view without rebuilding the entire window. Cell indices match GameBoard.
    //private final Circle[][] cells = new Circle[engine.getBoard().getNumRows()][engine.getBoard().getNumColumns()];
    private final Circle hoverToken = new Circle(27);
    private final StackPane hoverSlot = new StackPane(hoverToken);
    private final GridPane grid = new GridPane();
    // The result layer shares the board's space instead of opening another window.
    private final StackPane resultOverlay = new StackPane();
    private int hoveredColumn = -1;
    // Status shows the next player; feedback explains the most recent action.
    private final Label status = new Label();
    private final Label feedback = new Label("Click a column to drop a token.");

    private int searchDepth = 6; // Default search depth for AI moves
    private boolean resultShown;
    private final RadioButton aiOpponent = new RadioButton("AI opponent");
    private final RadioButton humanOpponent = new RadioButton("Human opponent");
    private final BooleanProperty gameStarted = new SimpleBooleanProperty(false);

    public ConnectFourGUI() {
        tokenColors.put(Token.RED, "#dc143c");
        tokenColors.put(Token.BLACK, "#222222");
        tokenColors.put(null, "#ffffff");
    }

    @Override
    public void init() {

        List<String> args = getParameters().getUnnamed();
        // Default dimension when no arguments are supplied
        int rows = 6;
        int columns = 7;
        int connect = 4; // Default connect value for Connect Four

        if(!args.isEmpty()) {
            if(args.size() != 3) {
                throw new IllegalArgumentException(
                    "Expected three arguments: rows, columns, and connect."
                );
            }
            rows = Integer.parseInt(args.get(0));
            columns = Integer.parseInt(args.get(1));
            connect = Integer.parseInt(args.get(2));

            if(rows < 4 || columns < 4) {
                throw new IllegalArgumentException(
                    "Rows and columns much each be at least 4. It is Connect 4, after all."
                );
            }
            if(connect < 3 || connect > Math.min(rows, columns)) {
                throw new IllegalArgumentException(
                    "Connect value must be at least 3 and at most the smaller of rows and columns."
                );
            }

        }
        engine = new GameEngine(rows, columns, connect);
        cells = new Circle[rows][columns];
    }

    /** JavaFX calls this once to build and show the application's main window. */
    @Override
    public void start(Stage stage) {
        // Start over with an empty board and red's turn.
        Button reset = new Button("New board");
        reset.setOnAction(event -> resetGame());

        // Choose the opponent before the first successful move of each game.
        ToggleGroup opponents = new ToggleGroup();
        aiOpponent.setToggleGroup(opponents);
        humanOpponent.setToggleGroup(opponents);
        aiOpponent.setSelected(true);
        aiOpponent.disableProperty().bind(gameStarted);
        humanOpponent.disableProperty().bind(gameStarted);
        VBox opponentControls = new VBox(6, new Label("Opponent"), aiOpponent, humanOpponent);

        // Sliders to adjust the board dimensions and connect value.
        Slider rowsSlider = new Slider(4, 12, engine.getBoard().getNumRows());
        Slider columnsSlider = new Slider(4, 12, engine.getBoard().getNumColumns());
        Slider connectSlider = new Slider(3,
            Math.min(engine.getBoard().getNumRows(), engine.getBoard().getNumColumns()), 4);
        Slider depthSlider = new Slider(2, 15, searchDepth);
        Label rowsValue = new Label();
        Label columnsValue = new Label();
        Label connectValue = new Label();
        Label depthValue = new Label();
        configureSlider(rowsSlider);
        configureSlider(columnsSlider);
        configureSlider(connectSlider);
        configureSlider(depthSlider);
        Runnable updateSliderLabels = () -> {
            rowsValue.setText(Integer.toString((int) Math.round(rowsSlider.getValue())));
            columnsValue.setText(Integer.toString((int) Math.round(columnsSlider.getValue())));
            connectValue.setText(Integer.toString((int) Math.round(connectSlider.getValue())));
            depthValue.setText(Integer.toString((int) Math.round(depthSlider.getValue())));
        };
        Runnable updateConnectRange = () -> {
            double maximum = Math.min(rowsSlider.getValue(), columnsSlider.getValue());
            connectSlider.setMax(maximum);
            if (connectSlider.getValue() > maximum) connectSlider.setValue(maximum);
            updateSliderLabels.run();
        };
        Runnable updateSearchDepth = () -> {
            searchDepth = (int) Math.round(depthSlider.getValue());
            updateSliderLabels.run();
        };
        rowsSlider.valueProperty().addListener((observable, oldValue, newValue) -> updateConnectRange.run());
        columnsSlider.valueProperty().addListener((observable, oldValue, newValue) -> updateConnectRange.run());
        connectSlider.valueProperty().addListener((observable, oldValue, newValue) -> updateSliderLabels.run());
        depthSlider.valueProperty().addListener((observable, oldValue, newValue) -> updateSearchDepth.run());
        updateSliderLabels.run();
        VBox depthControls = new VBox(10,
            new HBox(8, new Label("Search depth"), depthValue), depthSlider);
        // Unmanaged controls take up no space when playing another human.
        depthControls.visibleProperty().bind(aiOpponent.selectedProperty());
        depthControls.managedProperty().bind(depthControls.visibleProperty());
        // Stack each option vertically to fit the narrower left column.
        VBox dimensionControls = new VBox(10,
            new HBox(8, new Label("Rows"), rowsValue), rowsSlider,
            new HBox(8, new Label("Columns"), columnsValue), columnsSlider,
            new HBox(8, new Label("Connect"), connectValue), connectSlider,
            depthControls
        );
        Button applyDimensions = new Button("Apply size");
        applyDimensions.setOnAction(event -> {
            int rows = (int) Math.round(rowsSlider.getValue());
            int columns = (int) Math.round(columnsSlider.getValue());
            int connect = (int) Math.round(connectSlider.getValue());
            engine = new GameEngine(rows, columns, connect);
            cells = new Circle[rows][columns];
            hoveredColumn = -1;
            resultShown = false;
            gameStarted.set(false);
            hideGameResult();
            feedback.setText("Click a column to drop a token.");
            buildBoard();
            refreshBoard();
            resizeToFitBoard(stage);
        });
        
        buildBoard();

        VBox options = new VBox(10, reset, status, opponentControls,
                dimensionControls, applyDimensions, feedback);
        options.setMinWidth(0);
        options.setPrefWidth(180);
        status.setWrapText(true);
        feedback.setWrapText(true);

        // Keep larger boards accessible without pushing the options out of view.
        ScrollPane boardPane = new ScrollPane(grid);
        boardPane.setFitToWidth(true);
        boardPane.setFitToHeight(true);
        boardPane.setMinSize(0, 0);
        boardPane.setStyle("-fx-background-color: transparent; -fx-background: transparent;");

        resultOverlay.setVisible(false);
        resultOverlay.managedProperty().bind(resultOverlay.visibleProperty());
        resultOverlay.setPadding(new Insets(24));
        resultOverlay.setStyle("-fx-background-color: rgba(12, 25, 45, 0.55);");
        StackPane boardArea = new StackPane(boardPane, resultOverlay);
        boardArea.setMinSize(0, 0);

        // Percentages divide the space remaining after padding and the column gap.
        GridPane root = new GridPane();
        ColumnConstraints optionsColumn = new ColumnConstraints();
        optionsColumn.setPercentWidth(20);
        ColumnConstraints boardColumn = new ColumnConstraints();
        boardColumn.setPercentWidth(80);
        root.getColumnConstraints().addAll(optionsColumn, boardColumn);
        RowConstraints contentRow = new RowConstraints();
        contentRow.setVgrow(Priority.ALWAYS);
        root.getRowConstraints().add(contentRow);
        root.setHgap(20);
        root.add(options, 0, 0);
        root.add(boardArea, 1, 0);
        root.setPadding(new Insets(20));
        root.setStyle("-fx-background-color: #eef2f7; -fx-font-size: 14px;");
        // Apply the current model's colors and turn label before showing the stage.
        refreshBoard();
        stage.setTitle("Connect Four");
        stage.setScene(new Scene(root, 1000, 650));
        stage.setResizable(true);
        stage.setMinWidth(800);
        stage.show();
    }

    private void configureSlider(Slider slider) {
        slider.setMajorTickUnit(2);
        slider.setMinorTickCount(1);
        slider.setShowTickMarks(true);
        slider.setShowTickLabels(true);
        slider.setSnapToTicks(true);
        slider.setPrefWidth(115);
        slider.setMinWidth(0);
        slider.setMaxWidth(Double.MAX_VALUE);
    }

    /** Fits both columns to their content, keeping the options/board split at 20/80. */
    private void resizeToFitBoard(Stage stage) {
        GridPane root = (GridPane) stage.getScene().getRoot();
        Region options = (Region) root.getChildren().get(0);
        StackPane boardArea = (StackPane) root.getChildren().get(1);
        ScrollPane boardPane = (ScrollPane) boardArea.getChildren().get(0);
        // Resolve control skins and font sizes before measuring the rebuilt board.
        root.applyCss();
        // Measure the grid itself: the scroll pane can still cache the old
        // content dimensions immediately after a board rebuild.
        Insets border = boardPane.getInsets();
        double boardWidth = grid.prefWidth(-1) + border.getLeft() + border.getRight() + 2;
        double boardHeight = grid.prefHeight(-1) + border.getTop() + border.getBottom() + 2;
        double columnsWidth = Math.max(options.prefWidth(-1) / 0.2, boardWidth / 0.8);
        double contentHeight = Math.max(options.prefHeight(columnsWidth * 0.2),
                boardHeight);
        Insets padding = root.getPadding();
        root.setPrefSize(Math.ceil(columnsWidth + root.getHgap()
                + padding.getLeft() + padding.getRight()),
                Math.ceil(contentHeight + padding.getTop() + padding.getBottom()));
        double frameWidth = Math.max(0, stage.getWidth() - stage.getScene().getWidth());
        double frameHeight = Math.max(0, stage.getHeight() - stage.getScene().getHeight());

        // If the full board exceeds the display, keep the window on screen;
        // the board's scroll pane still gives access to every cell.
        Rectangle2D screen = Screen.getScreensForRectangle(stage.getX(), stage.getY(),
                stage.getWidth(), stage.getHeight()).getFirst().getVisualBounds();
        stage.setWidth(Math.min(root.getPrefWidth() + frameWidth, screen.getWidth()));
        stage.setHeight(Math.min(root.getPrefHeight() + frameHeight, screen.getHeight()));
        stage.setX(Math.max(screen.getMinX(), Math.min(stage.getX(), screen.getMaxX() - stage.getWidth())));
        stage.setY(Math.max(screen.getMinY(), Math.min(stage.getY(), screen.getMaxY() - stage.getHeight())));
    }

    /** Recreates the board view after its dimensions change. */
    private void buildBoard() {
        grid.getChildren().clear();
        // Row 0 reserves space for a token preview; rows 1–x are board cells.
        grid.setAlignment(Pos.CENTER);
        grid.setHgap(6);
        grid.setVgap(6);
        grid.setPadding(new Insets(12));
        // Only the playable rows have a blue background; the preview row
        // uses the surrounding window's background.
        Region boardBackground = new Region();
        boardBackground.setStyle("-fx-background-color: #2455a4; -fx-background-radius: 12;");
        boardBackground.setMouseTransparent(true);
        GridPane.setMargin(boardBackground, new Insets(-3, -12, -12, -12));
        grid.add(boardBackground, 0, 1, engine.getBoard().getNumColumns(), engine.getBoard().getNumRows());
        hoverSlot.setMinSize(64, 64);
        hoverSlot.setMouseTransparent(true);
        hoverToken.setStroke(Color.web("#17386d"));
        hoverToken.setVisible(false);
        grid.add(hoverSlot, 0, 0);
        for (int column = 0; column < engine.getBoard().getNumColumns(); column++) {
            for (int row = 0; row < engine.getBoard().getNumRows(); row++) {
                Circle cell = new Circle(27);
                cell.setStroke(Color.web("#17386d"));
                cells[row][column] = cell;
                // The slot provides a larger click target around the circle.
                // Clicking any row requests a drop into that column; the engine
                // chooses the lowest empty cell rather than the clicked cell.
                StackPane slot = new StackPane(cell);
                slot.setMinSize(64, 64);
                grid.add(slot, column, row + 1);
            }
        }
        grid.setOnMouseMoved(event -> updateHover(event.getSceneX(), event.getSceneY()));
        grid.setOnMouseEntered(event -> updateHover(event.getSceneX(), event.getSceneY()));
        grid.setOnMouseExited(event -> {
            hoveredColumn = -1;
            hoverToken.setVisible(false);
        });
        grid.setOnMouseClicked(event -> {
            updateHover(event.getSceneX(), event.getSceneY());
            if (event.getButton() == MouseButton.PRIMARY && hoveredColumn >= 0) {
                placeToken(hoveredColumn);
            }
        });
    }

    private void setFeedback(Integer gameState, int column) {
        switch (gameState) {
            case 1:
                feedback.setText("Red Won!");
                break;
            case -1:
                feedback.setText("Black won!");
                break;
            case 0:
                feedback.setText("Draw");
                break;
            case null:
                feedback.setText("Token placed in column " + (column + 1) + ".");
                break;
            default:
                break;
        }
    }
    /** Requests a move, reports whether it succeeded, and redraws the current state. */
    private void placeToken(int column) {
        if (engine.placeToken(column)) {
            gameStarted.set(true);
            setFeedback(engine.gameState(), column);
            if (aiOpponent.isSelected() && engine.gameState() == null
                    && engine.getCurrentPlayer() == Token.BLACK) {
                // If the game is not over, let the AI make its move.
                refreshBoard();
                Integer aiColumn = engine.abSearch(searchDepth);
                if (aiColumn != null) {
                    engine.placeToken(aiColumn);
                    setFeedback(engine.gameState(), aiColumn);
                }
            }
        } else {
            feedback.setText("Column " + (column + 1) + " is full or game is over.");
        }
        refreshBoard();
        showGameResult();
    }

    /** Starts another game using the current dimensions and search settings. */
    private void resetGame() {
        engine.reset();
        resultShown = false;
        gameStarted.set(false);
        hideGameResult();
        hoveredColumn = -1;
        feedback.setText("Click a column to drop a token.");
        refreshBoard();
    }

    /** Shows one result card over the board after either player finishes the game. */
    private void showGameResult() {
        Integer state = engine.gameState();
        if (state == null || resultShown) return;
        resultShown = true;

        String title;
        String message;
        if (state == Token.RED) {
            if (aiOpponent.isSelected()) title = "You win!";
            else title = "Red wins!";
            message = "Red made a winning line.";
        } else if (state == Token.BLACK) {
            if (aiOpponent.isSelected()) title = "Computer wins";
            else title = "Black wins!";
            message = "Black made a winning line.";
        } else {
            title = "It's a tie!";
            message = "The board is full. Neither side made a winning line.";
        }

        Label heading = new Label(title);
        heading.setStyle("-fx-font-size: 26px; -fx-font-weight: bold;");
        Label description = new Label(message);
        description.setWrapText(true);
        description.setMaxWidth(300);
        description.setStyle("-fx-text-alignment: center;");
        VBox content = new VBox(14, createResultGraphic(state), heading, description);
        content.setAlignment(Pos.CENTER);
        content.setPadding(new Insets(20));
        content.setMaxSize(360, Region.USE_PREF_SIZE);
        content.setStyle("-fx-background-color: #eef2f7; -fx-background-radius: 16;"
                + " -fx-effect: dropshadow(gaussian, rgba(0, 0, 0, 0.3), 20, 0, 0, 6);");

        Button playAgain = new Button("Play again");
        playAgain.setOnAction(event -> resetGame());
        Button close = new Button("Close");
        close.setOnAction(event -> hideGameResult());
        HBox actions = new HBox(12, playAgain, close);
        actions.setAlignment(Pos.CENTER);
        content.getChildren().add(actions);

        // The full-size dimmed layer intercepts board clicks behind the card.
        resultOverlay.getChildren().setAll(content);
        resultOverlay.setVisible(true);
        playAgain.requestFocus();
    }

    /** Dismisses the card so the final board can be inspected. */
    private void hideGameResult() {
        resultOverlay.setVisible(false);
        resultOverlay.getChildren().clear();
        grid.requestFocus();
    }

    /** Draws token artwork directly in JavaFX, without external image files. */
    private Canvas createResultGraphic(int state) {
        Canvas canvas = new Canvas(180, 120);
        GraphicsContext art = canvas.getGraphicsContext2D();
        art.setLineWidth(5);
        if (state == 0) {
            // Matching red and black tokens with an equals sign represent a tie.
            art.setFill(Color.web(tokenColors.get(Token.RED)));
            art.fillOval(5, 30, 65, 65);
            art.setFill(Color.web(tokenColors.get(Token.BLACK)));
            art.fillOval(110, 30, 65, 65);
            art.setStroke(Color.web("#2455a4"));
            art.strokeLine(79, 53, 101, 53);
            art.strokeLine(79, 70, 101, 70);
        } else {
            art.setFill(Color.web(tokenColors.get(state)));
            art.fillOval(45, 20, 90, 90);
            art.setStroke(Color.WHITE);
            if (state == Token.RED || !aiOpponent.isSelected()) {
                // A gold crown and a check mark celebrate the human's win.
                art.setFill(Color.web("#edb52c"));
                art.fillPolygon(new double[] {57, 54, 73, 90, 107, 126, 123},
                        new double[] {32, 5, 18, 0, 18, 5, 32}, 7);
                art.strokeLine(68, 66, 84, 82);
                art.strokeLine(84, 82, 114, 49);
            } else {
                // A disappointed token accompanies the computer's win.
                art.strokeLine(69, 48, 77, 48);
                art.strokeLine(103, 48, 111, 48);
                art.strokeArc(70, 72, 40, 25, 0, 180, ArcType.OPEN);
            }
        }
        return canvas;
    }

    /**
     * Finds the column under the mouse and positions the preview token above it.
     * Hides the preview when the mouse is outside the preview and board cells.
     * @param sceneX horizontal mouse position relative to the scene
     * @param sceneY vertical mouse position relative to the scene
     */
    private void updateHover(double sceneX, double sceneY) {
        // A resize can deliver mouse events before the next layout pulse.
        grid.layout();
        // Cell bounds use grid coordinates, so convert the scene position first.
        Point2D mouse = grid.sceneToLocal(sceneX, sceneY);
        // -1 means no column is selected unless the checks below find one.
        hoveredColumn = -1;

        // Row 0 holds the preview, row GameBoard.ROWS is the bottom playable row.
        // These corner cells define the active area
        Bounds first = grid.getCellBounds(0, 0);
        Bounds last = grid.getCellBounds(engine.getBoard().getNumColumns() - 1, engine.getBoard().getNumRows());
        if (mouse.getX() >= first.getMinX() && mouse.getX() <= last.getMaxX()
                && mouse.getY() >= first.getMinY() && mouse.getY() <= last.getMaxY()) {
            for (int column = 0; column < engine.getBoard().getNumColumns(); column++) {
                Bounds bounds = grid.getCellBounds(column, 0);
                // Assign half of each horizontal gap to the neighboring column
                // so the preview still appears when the mouse is between cells.
                if (mouse.getX() >= bounds.getMinX() - grid.getHgap() / 2
                        && mouse.getX() < bounds.getMaxX() + grid.getHgap() / 2) {
                    hoveredColumn = column;
                    break;
                }
            }
        }
        // Move the preview slot horizontally while keeping it in row 0.
        if (hoveredColumn >= 0) {
            GridPane.setColumnIndex(hoverSlot, hoveredColumn);
        }
        // Hide the token if no valid column was found at this mouse position.
        hoverToken.setVisible(hoveredColumn >= 0 && engine.gameState() == null);
    }

    /** Synchronizes cell colors, the hover token, and the turn label. */
    private void refreshBoard() {
        // Assume the board is full until at least one empty cell is found.
        boolean full = true;
        for (int column = 0; column < engine.getBoard().getNumColumns(); column++) {
            boolean columnFull = true;
            for (int row = 0; row < engine.getBoard().getNumRows(); row++) {
                Token token = engine.getBoard().getToken(row, column);
                // Empty cells are white, occupied cells use the token's color.
                Integer player = null;
                if (token != null) {
                    player = token.getColor();
                }
                cells[row][column].setFill(Color.web(tokenColors.get(player)));
                if (token == null) columnFull = false;
            }
            if (!columnFull) full = false;
        }
        hoverToken.setFill(Color.web(tokenColors.get(engine.getCurrentPlayer())));
        Integer state = engine.gameState();
        hoverToken.setVisible(hoveredColumn >= 0 && state == null);
        if (state != null && state == Token.RED) {
            if (aiOpponent.isSelected()) status.setText("You win!");
            else status.setText("Red wins!");
        } else if (state != null && state == Token.BLACK) {
            if (aiOpponent.isSelected()) status.setText("Computer wins");
            else status.setText("Black wins!");
        } else if (full) {
            status.setText("Board full");
        } else if (engine.getCurrentPlayer() == Token.RED) {
            status.setText("Red's turn");
        } else {
            status.setText("Black's turn");
        }
    }

    /** JavaFX Starter */
    public static void main(String[] args) {
        launch(args);
    }
}
