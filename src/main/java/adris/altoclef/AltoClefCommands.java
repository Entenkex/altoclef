package adris.altoclef;

import adris.altoclef.commands.*;
import adris.altoclef.commands.random.ScanCommand;
import adris.altoclef.commands.random.DummyTaskCommand;
import adris.altoclef.commandsystem.exception.CommandException;

/**
 * Initializes altoclef's built in commands.
 */
public class AltoClefCommands {

    public static void init() throws CommandException {
        // List commands here
        AltoClef.getCommandExecutor().registerNewCommand(
                new HelpCommand(),
                new GetCommand(),
                new ListCommand(),
                new EquipCommand(),
                new DepositCommand(),
                new StashCommand(),
                new GotoCommand(),
                new IdleCommand(),
                new HeroCommand(),
                new CoordsCommand(),
                new StatusCommand(),
                new InventoryCommand(),
                new LocateStructureCommand(),
                new StopCommand(),
                new PauseCommand(),
                new UnPauseCommand(),
                new SetGammaCommand(),
                new TestCommand(),
                new FoodCommand(),
                new ExploreCommand(),
                new MoveAwayCommand(),
                new MeatCommand(),
                new ReloadSettingsCommand(),
                new SettingCommand(),
                new SettingShortcutCommands.Modified(),
                new SettingShortcutCommands.Reset(),
                new SettingShortcutCommands.Toggle(),
                new ProfileCommand(),
                new RecipesCommand(),
                new PlanCommand(),
                new PlanCheckCommand(),
                new GamerCommand(),
                new MarvionCommand(),
                new DummyTaskCommand(),
                new FollowCommand(),
                new ScanCommand(),
                new GiveCommand(),
                new DumpCommand(),
                new SummaryCommand(),
                new TasksCommand()
        );
    }
}
