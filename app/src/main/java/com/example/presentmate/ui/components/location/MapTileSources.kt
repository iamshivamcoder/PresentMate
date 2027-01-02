package com.example.presentmate.ui.components.location

import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.util.MapTileIndex

/**
 * Reliable CARTO basemap tile sources replacing tile.openstreetmap.org, which blocks
 * generic Android package User-Agents with HTTP 403 error tiles.
 */
object MapTileSources {

    private const val CARTO_COPYRIGHT = "© OpenStreetMap contributors © CARTO"

    val CARTO_VOYAGER: OnlineTileSourceBase = object : OnlineTileSourceBase(
        "CartoVoyager",
        0,
        19,
        256,
        ".png",
        arrayOf(
            "https://a.basemaps.cartocdn.com/rastertiles/voyager/",
            "https://b.basemaps.cartocdn.com/rastertiles/voyager/",
            "https://c.basemaps.cartocdn.com/rastertiles/voyager/"
        ),
        CARTO_COPYRIGHT
    ) {
        override fun getTileURLString(pMapTileIndex: Long): String {
            return "${baseUrl}${MapTileIndex.getZoom(pMapTileIndex)}/${MapTileIndex.getX(pMapTileIndex)}/${MapTileIndex.getY(pMapTileIndex)}${imageFilenameEnding()}"
        }
    }

    val CARTO_DARK_MATTER: OnlineTileSourceBase = object : OnlineTileSourceBase(
        "CartoDarkMatter",
        0,
        19,
        256,
        ".png",
        arrayOf(
            "https://a.basemaps.cartocdn.com/dark_all/",
            "https://b.basemaps.cartocdn.com/dark_all/",
            "https://c.basemaps.cartocdn.com/dark_all/"
        ),
        CARTO_COPYRIGHT
    ) {
        override fun getTileURLString(pMapTileIndex: Long): String {
            return "${baseUrl}${MapTileIndex.getZoom(pMapTileIndex)}/${MapTileIndex.getX(pMapTileIndex)}/${MapTileIndex.getY(pMapTileIndex)}${imageFilenameEnding()}"
        }
    }

    /** Returns Dark Matter tiles for dark/vibrant themes and Voyager tiles for light themes. */
    fun tileSourceFor(isDark: Boolean): OnlineTileSourceBase {
        return if (isDark) CARTO_DARK_MATTER else CARTO_VOYAGER
    }
}
