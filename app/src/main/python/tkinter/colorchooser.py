def askcolor(color=None, **options):
    # Returns (rgb_tuple, hex_string)
    # Default placeholder
    c = color if color and str(color).startswith('#') else '#4CAF50'
    return ((76, 175, 80), c)
