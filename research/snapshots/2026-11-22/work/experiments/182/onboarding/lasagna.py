"""Calculate preparation and baking times for Guido's lasagna."""

EXPECTED_BAKE_TIME = 40
PREPARATION_TIME = 2


def bake_time_remaining(elapsed_bake_time):
    """Return minutes still required for the expected baking time."""
    return EXPECTED_BAKE_TIME - elapsed_bake_time


def preparation_time_in_minutes(number_of_layers):
    """Return preparation minutes for the requested number of layers."""
    return PREPARATION_TIME * number_of_layers


def elapsed_time_in_minutes(number_of_layers, elapsed_bake_time):
    """Return total preparation and elapsed baking time in minutes."""
    return preparation_time_in_minutes(number_of_layers) + elapsed_bake_time
